package cs.youtrade.payment.trybit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonParser;
import cs.youtrade.payment.config.HeleketCredentials;
import cs.youtrade.payment.config.PaymentProject;
import cs.youtrade.payment.config.PaymentProjectProperties;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.controller.FinanceController;
import cs.youtrade.payment.controller.InnerPaymentController;
import cs.youtrade.payment.controller.heleket.HeleketController;
import cs.youtrade.payment.controller.trybit.TrybitController;
import cs.youtrade.payment.finance.FinanceAccess;
import cs.youtrade.payment.finance.FinanceCursorCodec;
import cs.youtrade.payment.finance.FinanceHistory;
import cs.youtrade.payment.finance.FinanceProperties;
import cs.youtrade.payment.finance.provider.HeleketFinanceProvider;
import cs.youtrade.payment.finance.provider.TrybitFinanceProvider;
import cs.youtrade.payment.service.trybit.TrybitPaymentService;
import cs.youtrade.payment.service.heleket.HeleketPaymentService;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import cs.youtrade.payment.util.heleket.HeleketSignatureProcessor;
import cs.youtrade.payment.util.trybit.TrybitCommunicationEndpoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static cs.youtrade.payment.trybit.TrybitTestProjects.PRIMARY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfSystemProperty(named = "trybit.test.base-url", matches = ".+")
class TrybitApiContractTest {
    private static final String SHARED_HELEKET_KEY = "shared-heleket-key";

    @Test
    @SuppressWarnings("unchecked")
    void routesSharedKeyHeleketCallbacksByInvoiceOwnership() throws Exception {
        String baseUrl = System.getProperty("trybit.test.base-url");
        String sharedKey = SHARED_HELEKET_KEY;
        var projects = sharedHeleketProjects();
        var redis = (RedisTemplate<String, String>) mock(RedisTemplate.class);
        var stream = (StreamOperations<String, String, String>) mock(StreamOperations.class);
        when(redis.<String, String>opsForStream()).thenReturn(stream);
        when(stream.add(any(MapRecord.class))).thenReturn(RecordId.of("1-0"));
        var endpoint = new HeleketCommunicationEndpoint(projects, baseUrl.replaceFirst("/trybit/v2$", "/heleket/v1"),
                "https://pay.example.com/webhook/heleket");
        var mvc = MockMvcBuilders.standaloneSetup(
                new HeleketController(new HeleketPaymentService(redis, "youtrade-payment", projects), projects, endpoint)).build();

        var invoice = endpoint.createPayment(TrybitTestProjects.TWISTER_PAY, "shared-key-order", new BigDecimal("100.25"))
                .getResponse().getResult();
        String body = ("{\"uuid\":\"%s\",\"order_id\":\"%s\",\"status\":\"paid\",\"amount\":\"100.25\","
                + "\"additional_data\":\"Оплата\\/заказ\"}")
                .formatted(invoice.getUuid(), invoice.getOrderId());
        mvc.perform(post("/webhook/heleket/twister-pay").contentType(MediaType.APPLICATION_JSON)
                        .header("X-Real-IP", "91.227.144.71").content(signHeleket(body.replace("\\/", "/"), sharedKey)))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/webhook/heleket/lis-tm").contentType(MediaType.APPLICATION_JSON)
                        .header("X-Real-IP", "91.227.144.71").content(signHeleket(body, sharedKey)))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/webhook/heleket/twister-pay").contentType(MediaType.APPLICATION_JSON)
                        .header("X-Real-IP", "91.227.144.71")
                        .content(signHeleket(body.replace("shared-key-order", "another-order"), sharedKey)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(redis);

        for (String url : new String[]{"/webhook/heleket", "/webhook/heleket/twister-pay"}) {
            mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON)
                            .header("X-Real-IP", "91.227.144.71").content(signHeleket(body, sharedKey)))
                    .andExpect(status().isOk());
        }
        verify(stream, times(2)).add(org.mockito.ArgumentMatchers.<MapRecord<String, String, String>>argThat(record -> {
            var event = com.google.gson.JsonParser.parseString(record.getValue().get("payload")).getAsJsonObject();
            return TrybitTestProjects.TWISTER_PAY.equals(event.get("project").getAsString())
                    && "shared-key-order".equals(event.get("id").getAsString());
        }));
    }

    @ParameterizedTest
    @CsvSource({"1, 200, 1", "2, 502, 0"})
    @SuppressWarnings("unchecked")
    void retriesSharedKeyHeleketOwnershipAtMostOnce(int unavailableResponses, int expectedStatus,
                                                   int expectedPublications) throws Exception {
        var projects = sharedHeleketProjects();
        String baseUrl = System.getProperty("trybit.test.base-url").replaceFirst("/trybit/v2$", "/heleket/v1");
        var redis = (RedisTemplate<String, String>) mock(RedisTemplate.class);
        var stream = (StreamOperations<String, String, String>) mock(StreamOperations.class);
        when(redis.<String, String>opsForStream()).thenReturn(stream);
        when(stream.add(any(MapRecord.class))).thenReturn(RecordId.of("1-0"));
        try (var endpoint = new HeleketCommunicationEndpoint(projects, baseUrl, "https://pay.example.com/webhook/heleket")) {
            String order = "retry-ownership-" + unavailableResponses;
            var invoice = endpoint.createPayment(TrybitTestProjects.TWISTER_PAY, order, BigDecimal.TEN)
                    .getResponse().getResult();
            var mvc = MockMvcBuilders.standaloneSetup(
                    new HeleketController(new HeleketPaymentService(redis, "youtrade-payment", projects), projects, endpoint))
                    .build();
            String body = "{\"uuid\":\"%s\",\"order_id\":\"%s\",\"status\":\"paid\",\"amount\":\"10\"}"
                    .formatted(invoice.getUuid(), invoice.getOrderId());
            mvc.perform(post("/webhook/heleket/twister-pay").contentType(MediaType.APPLICATION_JSON)
                            .header("X-Real-IP", "91.227.144.71").content(signHeleket(body, SHARED_HELEKET_KEY)))
                    .andExpect(status().is(expectedStatus));
            verify(stream, times(expectedPublications)).add(any(MapRecord.class));
        }
    }

    @Test
    void doesNotRetryHeleketPaymentCreationAfter503() throws Exception {
        var projects = sharedHeleketProjects();
        String baseUrl = System.getProperty("trybit.test.base-url").replaceFirst("/trybit/v2$", "/heleket/v1");
        try (var endpoint = new HeleketCommunicationEndpoint(projects, baseUrl, "https://pay.example.com/webhook/heleket")) {
            var result = endpoint.createPayment(TrybitTestProjects.TWISTER_PAY, "retry-creation-" + UUID.randomUUID(),
                    BigDecimal.TEN);
            assertEquals(503, result.getStatus());
        }
    }

    private static PaymentProjects sharedHeleketProjects() {
        return new PaymentProjects(new PaymentProjectProperties(
                new PaymentProject(new HeleketCredentials(TrybitTestProjects.PRIMARY_HELEKET.merchantId(), null), null, null),
                new PaymentProject(new HeleketCredentials(TrybitTestProjects.OTHER_HELEKET.merchantId(), null), null, null)),
                SHARED_HELEKET_KEY);
    }

    @Test
    @SuppressWarnings("unchecked")
    void realHttpClientAndWebhookUseContractAndHandleUpstreamFailures() throws Exception {
        String baseUrl = System.getProperty("trybit.test.base-url");
        var redis = (RedisTemplate<String, String>) mock(RedisTemplate.class);
        var stream = (StreamOperations<String, String, String>) mock(StreamOperations.class);
        when(redis.<String, String>opsForStream()).thenReturn(stream);
        when(stream.add(any(MapRecord.class))).thenReturn(RecordId.of("1-0"));
        try (var endpoint = new AutoClosingEndpoint(baseUrl)) {
            var projects = TrybitTestProjects.multiple();
            var service = new TrybitPaymentService(endpoint.client, redis, "youtrade-payment", projects);
            String heleketUrl = baseUrl.replaceFirst("/trybit/v2$", "/heleket/v1");
            var heleket = new HeleketCommunicationEndpoint(projects, heleketUrl, "https://pay.example.com/webhook/heleket");
            var mvc = MockMvcBuilders.standaloneSetup(new TrybitController(service),
                    new InnerPaymentController(heleket, service, projects),
                    new HeleketController(new HeleketPaymentService(redis, "youtrade-payment", projects), projects, heleket)).build();

            mvc.perform(post("/payment/create/heleket").param("project", TrybitTestProjects.LIS_TM)
                            .param("id", "legacy-order").param("amount", "100.25"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.url").value("https://pay.heleket.hk/pay/test-merchant"));
            mvc.perform(post("/payment/create/heleket").param("project", TrybitTestProjects.TWISTER_PAY)
                            .param("id", "second-order").param("amount", "100.25"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.url").value("https://pay.heleket.hk/pay/second-merchant"));
            String heleketBody = "{\"order_id\":\"second-order\",\"status\":\"paid_over\","
                    + "\"amount\":\"100.25\",\"payment_amount_usd\":\"110.00\"}";
            mvc.perform(post("/webhook/heleket/twister-pay").contentType(MediaType.APPLICATION_JSON)
                            .header("X-Real-IP", "91.227.144.71").content(signHeleket(heleketBody, TrybitTestProjects.PRIMARY_HELEKET.apiKey())))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(redis);
            mvc.perform(post("/webhook/heleket/twister-pay").contentType(MediaType.APPLICATION_JSON)
                            .header("X-Real-IP", "91.227.144.71").content(signHeleket(heleketBody, TrybitTestProjects.OTHER_HELEKET.apiKey())))
                    .andExpect(status().isOk());
            verify(stream).add(org.mockito.ArgumentMatchers.<MapRecord<String, String, String>>argThat(record -> {
                var event = com.google.gson.JsonParser.parseString(record.getValue().get("payload")).getAsJsonObject();
                return TrybitTestProjects.TWISTER_PAY.equals(event.get("project").getAsString())
                        && "HELEKET".equals(event.get("type").getAsString())
                        && event.get("amount").getAsBigDecimal().compareTo(new BigDecimal("100.25")) == 0
                        && !event.has("paidAt");
            }));
            clearInvocations(redis, stream);

            // Seed an existing invoice directly in the local provider simulation.
            var existing = endpoint.client.createPayment(PRIMARY, "contract-order", new BigDecimal("100.25"));
            assertEquals("https://pay.trybit.com/89UX09KA", existing.link());
            assertEquals(0, new BigDecimal("100.25").compareTo(existing.amountUsd()));
            mvc.perform(post("/payment/create/trybit").param("project", TrybitTestProjects.LIS_TM)
                            .param("id", "blocked-order").param("amount", "100.25"))
                    .andExpect(status().isServiceUnavailable());
            var today = java.time.LocalDate.now(java.time.ZoneOffset.UTC);
            var listed = endpoint.client.listInvoices(PRIMARY, today.minusDays(1), today, 0, 100);
            org.junit.jupiter.api.Assertions.assertEquals(1, listed.size());
            org.junit.jupiter.api.Assertions.assertEquals("contract-order", listed.getFirst().orderId());
            org.junit.jupiter.api.Assertions.assertEquals("created", listed.getFirst().status());
            org.junit.jupiter.api.Assertions.assertTrue(endpoint.client.listInvoices(PRIMARY, today.minusDays(1), today, 100, 100).isEmpty());
            endpoint.client.createPayment(TrybitTestProjects.OTHER, "second-order", new BigDecimal("100.25"));
            mvc.perform(post("/payment/create/trybit").param("project", TrybitTestProjects.TWISTER_PAY)
                            .param("id", "blocked-order").param("amount", "100.25"))
                    .andExpect(status().isServiceUnavailable());
            var secondInvoices = endpoint.client.listInvoices(TrybitTestProjects.OTHER, today.minusDays(1), today, 0, 100);
            org.junit.jupiter.api.Assertions.assertEquals("second-order", secondInvoices.getFirst().orderId());
            control(baseUrl, "{\"status\":\"overpaid\",\"date_finished\":\"2026-11-28 14:15:16.123456\","
                    + "\"amount_paid_usd\":110.00}");
            String notification = new ObjectMapper().writeValueAsString(Map.of("status", "success",
                    "invoice_id", "89UX09KA", "order_id", "contract-order", "token", TrybitTestToken.valid()));
            mvc.perform(post("/webhook/trybit/notification").contentType(MediaType.APPLICATION_JSON).content(notification))
                    .andExpect(status().isOk()).andExpect(content().string("true"));
            verify(stream).add(org.mockito.ArgumentMatchers.<MapRecord<String, String, String>>argThat(record -> {
                var event = com.google.gson.JsonParser.parseString(record.getValue().get("payload")).getAsJsonObject();
                return event.get("amount").getAsBigDecimal().compareTo(new BigDecimal("100.25")) == 0
                        && event.get("status").getAsString().equals("COMPLETED")
                        && "2026-11-28T14:15:16.123456Z".equals(event.get("paidAt").getAsString());
            }));

            clearInvocations(redis, stream);
            for (String failure : new String[]{"upstream", "invalid-json", "api-error"}) {
                control(baseUrl, "{\"failure\":\"" + failure + "\"}");
                mvc.perform(post("/webhook/trybit/notification").contentType(MediaType.APPLICATION_JSON).content(notification))
                        .andExpect(status().isBadGateway());
            }
            verifyNoInteractions(redis, stream);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void financeReadsRealLocalHttpAndAgreesWithOneVerifiedRedisEventPerProvider() throws Exception {
        String baseUrl = System.getProperty("trybit.test.base-url");
        String heleketUrl = baseUrl.replaceFirst("/trybit/v2$", "/heleket/v1");
        control(baseUrl, "{}");
        var projects = TrybitTestProjects.multiple();
        var redis = (RedisTemplate<String, String>) mock(RedisTemplate.class);
        var stream = (StreamOperations<String, String, String>) mock(StreamOperations.class);
        when(redis.<String, String>opsForStream()).thenReturn(stream);
        when(stream.add(any(MapRecord.class))).thenReturn(RecordId.of("1-0"));
        var heleket = new HeleketCommunicationEndpoint(projects, heleketUrl, "https://pay.example.com/webhook/heleket");
        try (var endpoint = new AutoClosingEndpoint(baseUrl)) {
            var config = new FinanceProperties(Map.of("lis-tm", "test-finance-token", "twister-pay", "other-finance-token"),
                    "fixture-cursor-signing-key-not-used-in-production");
            var history = new FinanceHistory(List.of(new HeleketFinanceProvider(heleket, projects),
                    new TrybitFinanceProvider(endpoint.client, projects)), new FinanceCursorCodec(config));
            var mvc = MockMvcBuilders.standaloneSetup(
                    new FinanceController(new FinanceAccess(projects, config), history),
                    new HeleketController(new HeleketPaymentService(redis, "youtrade-payment", projects), projects, heleket),
                    new TrybitController(new TrybitPaymentService(endpoint.client, redis, "youtrade-payment", projects)))
                    .build();
            var json = new ObjectMapper();
            var first = json.readTree(mvc.perform(financeRequest()).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].merchantAmount.amount").value("10.5"))
                    .andExpect(jsonPath("$.items[0].merchantAmount.currency").value("USDC"))
                    .andExpect(jsonPath("$.items[0].customerAmount.amountUsd").value("11"))
                    .andExpect(jsonPath("$.hasMore").value(true)).andReturn().getResponse().getContentAsString());
            var second = json.readTree(mvc.perform(financeRequest().param("cursor", first.get("nextCursor").asText()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].providerInvoiceId").value("INV-FINANCE-1"))
                    .andExpect(jsonPath("$.items[0].fees[0].amountUsd").value("1"))
                    .andExpect(jsonPath("$.hasMore").value(true)).andReturn().getResponse().getContentAsString());
            mvc.perform(financeRequest().param("cursor", second.get("nextCursor").asText()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].providerInvoiceId").value("INV-FINANCE-101"))
                    .andExpect(jsonPath("$.hasMore").value(false));
            verifyNoInteractions(redis, stream);

            String body = json.readTree("""
                    {
                      "order_id":"finance-heleket-order","uuid":"e73ad92d-cfaf-457b-a055-cbfeab57f815",
                      "amount":"10.00","status":"paid_over","is_final":true,
                      "payment_amount":"11.00","payment_amount_usd":"11.00","merchant_amount":"10.75",
                      "payer_currency":"USDT","convert":{"amount":"10.50","to_currency":"USDC","rate":"0.976744186"}
                    }
                    """).toString();
            mvc.perform(post("/webhook/heleket/lis-tm").header("X-Real-IP", "91.227.144.71")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(signHeleket(body, TrybitTestProjects.PRIMARY_HELEKET.apiKey())))
                    .andExpect(status().isOk());
            var notification = json.writeValueAsString(Map.of("status", "success", "invoice_id", "INV-FINANCE-1",
                    "order_id", "finance-trybit-order-1", "token", TrybitTestToken.valid()));
            mvc.perform(post("/webhook/trybit/notification").contentType(MediaType.APPLICATION_JSON).content(notification))
                    .andExpect(status().isOk());
            var events = ArgumentCaptor.<MapRecord<String, String, String>>captor();
            verify(stream, times(2)).add(events.capture());
            var heleketEvent = JsonParser.parseString(events.getAllValues().getFirst().getValue().get("payload")).getAsJsonObject();
            var trybitEvent = JsonParser.parseString(events.getAllValues().getLast().getValue().get("payload")).getAsJsonObject();
            assertEquals(0, new BigDecimal("10").compareTo(heleketEvent.get("amount").getAsBigDecimal()));
            assertEquals(0, new BigDecimal("11").compareTo(heleketEvent.get("receivedAmountUsd").getAsBigDecimal()));
            assertEquals("10.5", heleketEvent.getAsJsonObject("finance").getAsJsonObject("merchantAmount").get("amount").getAsString());
            assertEquals("credit-0076133b1ea2a5b8b37fb4169d1ce64dc65e3d93a9b6678ac37e0ebbc2868bfe",
                    first.at("/items/0/movementId").asText());
            assertEquals(first.at("/items/0/movementId").asText(), heleketEvent.getAsJsonObject("finance").get("movementId").getAsString());
            assertFalse(heleketEvent.has("paidAt"));
            assertEquals(0, new BigDecimal("12").compareTo(trybitEvent.get("receivedAmountUsd").getAsBigDecimal()));
            assertEquals("credit-ed04cde7a60364a9545ab6047fa17b89ced040194d9326415f22955ab50000df",
                    second.at("/items/0/movementId").asText());
            assertEquals(second.at("/items/0/movementId").asText(), trybitEvent.getAsJsonObject("finance").get("movementId").getAsString());
        } finally {
            heleket.close();
        }
    }

    private static MockHttpServletRequestBuilder financeRequest() {
        return get("/payment/finance/movements").header("Authorization", "Bearer test-finance-token")
                .param("project", "lis-tm").param("from", "2024-02-29").param("to", "2024-02-29");
    }

    private String signHeleket(String body, String key) {
        return body.substring(0, body.length() - 1) + ",\"sign\":\""
                + HeleketSignatureProcessor.generateSignature(body, key) + "\"}";
    }

    private void control(String baseUrl, String json) throws Exception {
        URI uri = URI.create(baseUrl.substring(0, baseUrl.length() - "/v2".length()) + "/__control");
        var request = HttpRequest.newBuilder(uri).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build();
        try (var client = HttpClient.newHttpClient()) {
            org.junit.jupiter.api.Assertions.assertEquals(200, client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode());
        }
    }

    private static final class AutoClosingEndpoint implements AutoCloseable {
        final TrybitCommunicationEndpoint client;

        AutoClosingEndpoint(String baseUrl) {
            client = new TrybitCommunicationEndpoint(baseUrl);
        }

        @Override
        public void close() throws Exception {
            client.close();
        }
    }
}
