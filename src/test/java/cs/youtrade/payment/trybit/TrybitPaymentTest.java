package cs.youtrade.payment.trybit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonParser;
import cs.youtrade.payment.service.heleket.HeleketPaymentService;
import org.springframework.web.server.ResponseStatusException;
import cs.youtrade.payment.controller.InnerPaymentController;
import cs.youtrade.payment.controller.trybit.TrybitController;
import cs.youtrade.payment.service.trybit.TrybitPaymentService;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import cs.youtrade.payment.util.trybit.TrybitCommunicationEndpoint;
import cs.youtrade.payment.util.trybit.dto.TrybitInvoice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static cs.youtrade.payment.trybit.TrybitTestProjects.PRIMARY;
import static cs.youtrade.payment.trybit.TrybitTestProjects.OTHER;
import static cs.youtrade.payment.trybit.TrybitTestProjects.LIS_TM;
import static cs.youtrade.payment.trybit.TrybitTestProjects.TWISTER_PAY;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TrybitPaymentTest {
    private static final String CALLBACK = "/webhook/trybit/notification";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private TrybitCommunicationEndpoint endpoint;
    private RedisTemplate<String, String> redis;
    private StreamOperations<String, String, String> stream;
    private MockMvc mvc;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        endpoint = mock(TrybitCommunicationEndpoint.class);
        redis = mock(RedisTemplate.class);
        stream = mock(StreamOperations.class);
        when(redis.<String, String>opsForStream()).thenReturn(stream);
        when(stream.add(any(MapRecord.class))).thenReturn(RecordId.of("1-0"));
        var projects = TrybitTestProjects.multiple();
        var service = new TrybitPaymentService(endpoint, redis, "youtrade-payment", projects);
        mvc = MockMvcBuilders.standaloneSetup(new TrybitController(service),
                new InnerPaymentController(mock(HeleketCommunicationEndpoint.class), service, projects)).build();
    }

    @Test
    void exposesAvailableMethodsAndRequiresAnExplicitProject() throws Exception {
        var projects = TrybitTestProjects.single();
        var service = new TrybitPaymentService(endpoint, redis, "youtrade-payment", projects);
        var heleket = mock(HeleketCommunicationEndpoint.class);
        var payment = MockMvcBuilders.standaloneSetup(new InnerPaymentController(heleket, service, projects)).build();

        payment.perform(get("/payment/methods").param("project", LIS_TM))
                .andExpect(status().isOk()).andExpect(content().json("[\"HELEKET\",\"TRYBIT\"]"));
        payment.perform(get("/payment/methods").param("project", TWISTER_PAY))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        payment.perform(get("/payment/methods").param("project", "unknown"))
                .andExpect(status().isBadRequest());
        payment.perform(get("/payment/methods")).andExpect(status().isBadRequest());
        payment.perform(post("/payment/create/trybit").param("id", "order-1").param("amount", "10"))
                .andExpect(status().isBadRequest());
        payment.perform(post("/payment/create/heleket").param("id", "order-1").param("amount", "10"))
                .andExpect(status().isBadRequest());
        payment.perform(post("/payment/create/trybit").param("project", TWISTER_PAY)
                        .param("id", "order-1").param("amount", "10"))
                .andExpect(status().isServiceUnavailable());

        verifyNoInteractions(heleket, endpoint, redis);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1E-21", "1E-31", "1E32", "1E-2147483648"})
    void blocksTrybitCreditBeforeOptionalFieldsCanBeDiscarded(String received) throws Exception {
        var details = JsonParser.parseString(String.format("""
                {"received":"%s","currency":{"code":"USDT"}}
                """, received)).getAsJsonObject();
        when(endpoint.getInvoice(PRIMARY, "INV-89UX09KA")).thenReturn(new TrybitInvoice(
                "INV-89UX09KA", null, "paid", "order-1", BigDecimal.TEN, null, details));
        mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON).content(notification()))
                .andExpect(status().isBadGateway());
        verifyNoInteractions(redis);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1E-21", "1E-31", "1E32", "1E-2147483648"})
    void blocksHeleketCreditBeforeOptionalFieldsCanBeDiscarded(String received) {
        var service = new HeleketPaymentService(redis, "youtrade-payment", TrybitTestProjects.multiple());
        var body = String.format("""
                {"uuid":"invoice","order_id":"order","amount":10,"status":"paid",
                 "merchant_amount":"%s","payer_currency":"USDT"}
                """, received);
        var failure = assertThrows(ResponseStatusException.class, () -> service.proceed(LIS_TM, body));
        assertEquals(400, failure.getStatusCode().value());
        verifyNoInteractions(redis);
    }

    @Test
    void rejectsFractionBelowAccountingUnitBeforeProviderCall() throws Exception {
        var heleket = mock(HeleketCommunicationEndpoint.class);
        var projects = TrybitTestProjects.multiple();
        var service = new TrybitPaymentService(endpoint, redis, "youtrade-payment", projects);
        var payment = MockMvcBuilders.standaloneSetup(new InnerPaymentController(heleket, service, projects)).build();
        for (String provider : new String[]{"trybit", "heleket"}) {
            payment.perform(post("/payment/create/" + provider).param("project", LIS_TM)
                            .param("id", "order-1").param("amount", "1.000000000000000000001"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(endpoint, heleket, redis);
    }

    @Test
    void createsUsdPaymentWithSamePublicResponseAsHeleket() throws Exception {
        when(endpoint.createPayment(PRIMARY, "order-1", new BigDecimal("100.25")))
                .thenReturn(new TrybitInvoice("INV-89UX09KA", "https://pay.trybit.com/89UX09KA",
                        "created", null, new BigDecimal("100.25"), null));
        mvc.perform(post("/payment/create/trybit").param("project", LIS_TM).param("id", "order-1").param("amount", "100.25"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("order-1"))
                .andExpect(jsonPath("$.amount").value(100.25)).andExpect(jsonPath("$.type").value("TRYBIT"))
                .andExpect(jsonPath("$.url").value("https://pay.trybit.com/89UX09KA"));
        verifyNoInteractions(redis);
    }

    @Test
    void rejectsInvalidCreateRequestBeforeCallingProvider() throws Exception {
        mvc.perform(post("/payment/create/trybit").param("project", LIS_TM).param("id", "order-1").param("amount", "0"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/payment/create/trybit").param("project", LIS_TM).param("id", " ").param("amount", "10"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(endpoint, redis);
    }

    @ParameterizedTest
    @CsvSource({"paid,COMPLETED", "overpaid,COMPLETED", "partial,PENDING", "created,PENDING", "canceled,CANCELLED", "failed,CANCELLED"})
    void verifiesInvoiceAndPublishesAuthoritativeUsdAmount(String providerStatus, String expectedStatus) throws Exception {
        when(endpoint.getInvoice(PRIMARY, "INV-89UX09KA")).thenReturn(new TrybitInvoice(
                "INV-89UX09KA", null, providerStatus, "order-1", new BigDecimal("100.25"),
                "2026-11-28 14:15:16.123456"));
        mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON).content(notification()))
                .andExpect(status().isOk()).andExpect(content().string("true"));
        verify(stream).add(org.mockito.ArgumentMatchers.<MapRecord<String, String, String>>argThat(record -> {
            assertEquals("youtrade-payment", record.getStream());
            var event = com.google.gson.JsonParser.parseString(record.getValue().get("payload")).getAsJsonObject();
            assertEquals(LIS_TM, event.get("project").getAsString());
            assertEquals("order-1", event.get("id").getAsString());
            assertEquals(new BigDecimal("100.25"), event.get("amount").getAsBigDecimal());
            assertEquals("TRYBIT", event.get("type").getAsString());
            assertEquals(expectedStatus, event.get("status").getAsString());
            if ("COMPLETED".equals(expectedStatus)) {
                assertEquals("2026-11-28T14:15:16.123456Z", event.get("paidAt").getAsString());
            } else {
                assertFalse(event.has("paidAt"));
            }
            return true;
        }));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "invalid-date")
    void publishesPaidInvoiceWithoutAnUnusableCompletionTime(String dateFinished) throws Exception {
        when(endpoint.getInvoice(PRIMARY, "INV-89UX09KA")).thenReturn(new TrybitInvoice(
                "INV-89UX09KA", null, "paid", "order-1", new BigDecimal("100.25"), dateFinished));
        mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON).content(notification()))
                .andExpect(status().isOk()).andExpect(content().string("true"));
        verify(stream).add(org.mockito.ArgumentMatchers.<MapRecord<String, String, String>>argThat(record -> {
            var event = com.google.gson.JsonParser.parseString(record.getValue().get("payload")).getAsJsonObject();
            return "COMPLETED".equals(event.get("status").getAsString()) && !event.has("paidAt");
        }));
    }

    @Test
    void acceptsFormPostbackAndTrailingSlash() throws Exception {
        when(endpoint.getInvoice(PRIMARY, "INV-89UX09KA")).thenReturn(invoice("paid", "order-1"));
        mvc.perform(post(CALLBACK + "/").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("status", "success").param("invoice_id", "89UX09KA")
                        .param("order_id", "order-1").param("token", TrybitTestToken.valid()))
                .andExpect(status().isOk());
        verify(stream).add(any(MapRecord.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "None", "null", " None "})
    void acknowledgesJsonWithoutOrderIdWithEmptyBodyAndNoApiOrRedisAccess(String orderId) throws Exception {
        var body = new java.util.LinkedHashMap<String, Object>();
        body.put("status", "success");
        body.put("invoice_id", "QPTSMP7H");
        body.put("order_id", orderId);
        body.put("token", TrybitTestToken.valid());
        // The actual provider delivery contains "None" in invoice_info.order_id.
        body.put("invoice_info", Map.of("uuid", "INV-QPTSMP7H", "order_id", "None", "test_mode", true));
        mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON).content(MAPPER.writeValueAsString(body)))
                .andExpect(status().isOk()).andExpect(content().string(""));
        verifyNoInteractions(endpoint, redis);
    }

    @Test
    void acknowledgesOmittedJsonOrderIdWithEmptyBody() throws Exception {
        String body = MAPPER.writeValueAsString(Map.of("status", "success", "invoice_id", "QPTSMP7H",
                "token", TrybitTestToken.valid()));
        mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(content().string(""));
        verifyNoInteractions(endpoint, redis);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"None", "null", " "})
    void acknowledgesFormWithoutOrderIdWithEmptyBodyAndNoApiOrRedisAccess(String orderId) throws Exception {
        var request = post(CALLBACK).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("status", "success").param("invoice_id", "QPTSMP7H").param("token", TrybitTestToken.valid());
        if (orderId != null) {
            request.param("order_id", orderId);
        }
        mvc.perform(request).andExpect(status().isOk()).andExpect(content().string(""));
        verifyNoInteractions(endpoint, redis);
    }

    @Test
    void stillRejectsUnsignedNotificationWithoutOrderId() throws Exception {
        mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"success\",\"invoice_id\":\"QPTSMP7H\",\"order_id\":null}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(endpoint, redis);
    }

    @Test
    void rejectsMissingOrForgedSignatureWithoutApiOrRedisAccess() throws Exception {
        for (String token : new String[]{"", "forged"}) {
            mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON)
                            .content(MAPPER.writeValueAsString(Map.of("status", "success", "invoice_id", "89UX09KA",
                                    "order_id", "order-1", "token", token))))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(endpoint, redis);
    }

    @Test
    void rejectsOrderMismatchAndUnknownStatusWithoutPublishing() throws Exception {
        when(endpoint.getInvoice(PRIMARY, "INV-89UX09KA")).thenReturn(invoice("paid", "another-order"));
        mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON).content(notification()))
                .andExpect(status().isBadRequest());
        when(endpoint.getInvoice(PRIMARY, "INV-89UX09KA")).thenReturn(invoice("unknown", "order-1"));
        mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON).content(notification()))
                .andExpect(status().isBadGateway());
        verifyNoInteractions(redis);
    }

    @Test
    void doesNotAcknowledgePaymentIfRedisWriteFails() throws Exception {
        when(endpoint.getInvoice(PRIMARY, "INV-89UX09KA")).thenReturn(invoice("paid", "order-1"));
        when(stream.add(any(MapRecord.class))).thenReturn(null);
        mvc.perform(post(CALLBACK).contentType(MediaType.APPLICATION_JSON).content(notification()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void usesSelectedProjectForCreationAndRejectsUnknownProject() throws Exception {
        var amount = new BigDecimal("100.25");
        when(endpoint.createPayment(OTHER, "order-1", amount))
                .thenReturn(new TrybitInvoice("INV-89UX09KA", "https://pay.trybit.com/89UX09KA",
                        "created", null, amount, null));
        mvc.perform(post("/payment/create/trybit").param("project", TWISTER_PAY).param("id", "order-1").param("amount", "100.25"))
                .andExpect(status().isOk());
        mvc.perform(post("/payment/create/trybit").param("project", "unknown").param("id", "order-1").param("amount", "100.25"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/payment/create/trybit").param("id", "order-1").param("amount", "100.25"))
                .andExpect(status().isBadRequest());
        verify(endpoint).createPayment(OTHER, "order-1", amount);
        verifyNoMoreInteractions(endpoint);
    }

    @Test
    void rejectsAnotherProjectsTokenAndPublishesWithSelectedProject() throws Exception {
        String callback = "/webhook/trybit/" + TWISTER_PAY + "/notification";
        mvc.perform(post(callback).contentType(MediaType.APPLICATION_JSON).content(notification()))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(endpoint, redis);

        when(endpoint.getInvoice(OTHER, "INV-89UX09KA")).thenReturn(invoice("paid", "order-1"));
        mvc.perform(post(callback).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("status", "success").param("invoice_id", "89UX09KA").param("order_id", "order-1")
                        .param("token", TrybitTestToken.valid(OTHER.secretKey())))
                .andExpect(status().isOk());
        verify(stream).add(org.mockito.ArgumentMatchers.<MapRecord<String, String, String>>argThat(record ->
                TWISTER_PAY.equals(com.google.gson.JsonParser.parseString(record.getValue().get("payload"))
                        .getAsJsonObject().get("project").getAsString())));
    }

    private TrybitInvoice invoice(String status, String orderId) {
        return new TrybitInvoice("INV-89UX09KA", null, status, orderId, new BigDecimal("100.25"), null);
    }

    private String notification() throws Exception {
        // invoice_info is untrusted, and amount_crypto is deliberately not a USD amount.
        return MAPPER.writeValueAsString(Map.of("status", "success", "invoice_id", "89UX09KA",
                "order_id", "order-1", "token", TrybitTestToken.valid(), "amount_crypto", 0.034187,
                "invoice_info", Map.of("status", "paid", "amount_usd", 999999)));
    }
}
