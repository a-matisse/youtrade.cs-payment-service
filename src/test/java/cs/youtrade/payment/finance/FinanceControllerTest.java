package cs.youtrade.payment.finance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cs.youtrade.payment.config.HeleketCredentials;
import cs.youtrade.payment.config.PaymentProject;
import cs.youtrade.payment.config.PaymentProjectProperties;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.config.TrybitCredentials;
import cs.youtrade.payment.controller.FinanceController;
import cs.youtrade.payment.finance.provider.HeleketFinanceProvider;
import cs.youtrade.payment.finance.provider.TrybitFinanceProvider;
import cs.youtrade.payment.util.gson.GsonConfig;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import cs.youtrade.payment.util.trybit.TrybitCommunicationEndpoint;
import cs.youtrade.payment.util.trybit.dto.TrybitApiResponse;
import cs.youtrade.payment.util.trybit.dto.TrybitInvoice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

public class FinanceControllerTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    private static final String PROJECT = "lis-tm";
    private static final String URI = "/payment/finance/movements";
    private static final String BEARER = "Bearer test-first-project";
    private static final HeleketCredentials HELEKET = new HeleketCredentials("test-merchant", "test-heleket-key");
    private static final TrybitCredentials TRYBIT = new TrybitCredentials("test-shop", "test-trybit-key", "test-trybit-secret");
    private static final ObjectMapper JSON = new ObjectMapper();
    private HeleketCommunicationEndpoint heleket;
    private TrybitCommunicationEndpoint trybit;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        heleket = mock(HeleketCommunicationEndpoint.class);
        trybit = mock(TrybitCommunicationEndpoint.class);
        var second = new PaymentProject(new HeleketCredentials("other-merchant", "other-key"), null, null);
        var projects = new PaymentProjects(new PaymentProjectProperties(new PaymentProject(HELEKET, TRYBIT, null), second), "");
        var config = new FinanceProperties(Map.of(PROJECT, "test-first-project", "twister-pay", "test-second-project"),
                "local-test-separate-cursor-secret-123456789");
        var providers = List.of(new TrybitFinanceProvider(trybit, projects), new HeleketFinanceProvider(heleket, projects));
        var history = new FinanceHistory(List.copyOf(providers), new FinanceCursorCodec(config));
        mvc = MockMvcBuilders.standaloneSetup(new FinanceController(new FinanceAccess(projects, config), history)).build();
    }

    @Test
    void partialAndEmptyPagesContinueAndTheEndCursorRemainsReadable() throws Exception {
        when(heleket.listInvoicePage(HELEKET, DAY, DAY, null)).thenReturn(
                heleketPage("provider-next", heleketInvoice("H1", "paid"), heleketInvoice("H2", "paid_over")));
        when(heleket.listInvoicePage(HELEKET, DAY, DAY, "provider-next")).thenReturn(
                heleketPage(null, heleketInvoice("H3", "cancel")));
        when(trybit.listInvoicePage(TRYBIT, DAY, DAY, 0, 100)).thenReturn(
                new TrybitApiResponse<>("success", List.of(trybitInvoice()), 1));

        String first = cursor(page(null)
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.coverageFrom").value(nullValue()))
                .andExpect(jsonPath("$.items[0].providerInvoiceId").value("H1"))
                .andExpect(jsonPath("$.items[0].merchantAmount.amount").value("9.7"))
                .andExpect(jsonPath("$.items[0].customerAmount.amountUsd").value("10.5"))
                .andExpect(jsonPath("$.items[0].fees").value(nullValue()))
                .andExpect(jsonPath("$.hasMore").value(true)));
        String second = cursor(page(first)
                .andExpect(jsonPath("$.items[0].providerInvoiceId").value("H2")));
        String third = cursor(page(second)
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.hasMore").value(true)));
        assertNotEquals(second, third);
        String end = cursor(page(third)
                .andExpect(jsonPath("$.items[0].provider").value("TRYBIT"))
                .andExpect(jsonPath("$.items[0].kind").value("CREDIT"))
                .andExpect(jsonPath("$.items[0].providerInvoiceId").value("INV-Z9"))
                .andExpect(jsonPath("$.hasMore").value(false)));
        page(end).andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.nextCursor").value(end));
        verify(trybit).listInvoicePage(TRYBIT, DAY, DAY, 0, 100);
    }

    @Test
    void invalidTokensProjectsAndPeriodsNeverContactProviders() throws Exception {
        mvc.perform(get(URI)).andExpect(status().isUnauthorized());
        mvc.perform(get(URI).header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        mvc.perform(get(URI).header("Authorization", BEARER).param("project", "twister-pay"))
                .andExpect(status().isForbidden());
        mvc.perform(get(URI).header("Authorization", BEARER).param("project", "steam-topup-test"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(URI).header("Authorization", BEARER).param("project", PROJECT)
                .param("from", "2026-12-01").param("to", "2027-01-01")).andExpect(status().isBadRequest());
        verifyNoInteractions(heleket, trybit);
    }

    @Test
    void tamperedOrCrossProjectCursorNeverContactsProviders() throws Exception {
        when(heleket.listInvoicePage(HELEKET, DAY, DAY, null)).thenReturn(heleketPage(null));
        String first = cursor(page(null));
        clearInvocations(heleket, trybit);
        String tampered = "X" + first.substring(1);
        mvc.perform(request(PROJECT, BEARER).param("cursor", tampered)).andExpect(status().isBadRequest());
        mvc.perform(request("twister-pay", "Bearer test-second-project").param("cursor", first))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(heleket, trybit);
    }

    @Test
    void retryingExistingCursorAfter503ReturnsTheSamePosition() throws Exception {
        when(heleket.listInvoicePage(HELEKET, DAY, DAY, null)).thenReturn(heleketPage(null));
        when(trybit.listInvoicePage(TRYBIT, DAY, DAY, 0, 100))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "provider failure"))
                .thenReturn(new TrybitApiResponse<>("success", List.of(trybitInvoice()), 1));
        String cursor = cursor(page(null));
        mvc.perform(request(PROJECT, BEARER).param("cursor", cursor)).andExpect(status().isServiceUnavailable());
        page(cursor).andExpect(jsonPath("$.items[0].providerInvoiceId").value("INV-Z9"))
                .andExpect(jsonPath("$.hasMore").value(false));
        verify(trybit, times(2)).listInvoicePage(TRYBIT, DAY, DAY, 0, 100);
    }

    @Test
    void rejectsAChangedSourcePageWhenResumingInsideIt() throws Exception {
        when(heleket.listInvoicePage(HELEKET, DAY, DAY, null))
                .thenReturn(heleketPage(null, heleketInvoice("H1", "paid"), heleketInvoice("H2", "paid")))
                .thenReturn(heleketPage(null, heleketInvoice("H4", "paid"), heleketInvoice("H1", "paid")));
        String cursor = cursor(page(null));
        mvc.perform(request(PROJECT, BEARER).param("cursor", cursor)).andExpect(status().isBadRequest());
    }

    private ResultActions page(String cursor) throws Exception {
        var request = request(PROJECT, BEARER);
        if (cursor != null) {
            request.param("cursor", cursor);
        }
        return mvc.perform(request).andExpect(status().isOk());
    }

    private static MockHttpServletRequestBuilder request(String project, String bearer) {
        return get(URI).header("Authorization", bearer).param("project", project)
                .param("from", DAY.toString()).param("to", DAY.toString()).param("limit", "1");
    }

    private String cursor(ResultActions response) throws Exception {
        return JSON.readTree(response.andReturn().getResponse().getContentAsString()).get("nextCursor").asText();
    }

    private static JsonObject heleketPage(String next, String... invoices) {
        String nextJson = "null";
        if (next != null) {
            nextJson = "\"" + next + "\"";
        }
        return JsonParser.parseString("""
                {"items":[%s],"paginate":{"nextCursor":%s}}
                """.formatted(String.join(",", invoices), nextJson)).getAsJsonObject();
    }

    private static String heleketInvoice(String id, String status) {
        return """
                {"uuid":"%s","order_id":"order-%s","status":"%s","is_final":true,
                 "created_at":"2026-12-01T00:00:00Z","payment_amount":"10.5","payment_amount_usd":"10.50",
                 "merchant_amount":"9.70","currency":"USD","payer_currency":"USDT"}
                """.formatted(id, id, status);
    }

    private static TrybitInvoice trybitInvoice() {
        return GsonConfig.createGson().fromJson("""
                {"uuid":"INV-Z9","status":"overpaid","order_id":"trybit-order","amount_usd":"10",
                "created":"2026-12-01 12:00:00.000000","date_finished":"2026-12-01 12:01:00.000000",
                "amount_paid":"0.012","amount_paid_usd":"12","received":"0.011","received_usd":"11",
                "currency":{"code":"LTC"},"side_commission":"client","side_commission_cc":"client"}
                """, TrybitInvoice.class);
    }
}
