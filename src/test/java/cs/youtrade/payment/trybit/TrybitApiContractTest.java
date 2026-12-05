package cs.youtrade.payment.trybit;

import com.fasterxml.jackson.databind.ObjectMapper;
import cs.youtrade.payment.config.HeleketCredentials;
import cs.youtrade.payment.config.PaymentProject;
import cs.youtrade.payment.config.PaymentProjectProperties;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.controller.InnerPaymentController;
import cs.youtrade.payment.controller.heleket.HeleketController;
import cs.youtrade.payment.controller.trybit.TrybitController;
import cs.youtrade.payment.service.trybit.TrybitPaymentService;
import cs.youtrade.payment.service.heleket.HeleketPaymentService;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import cs.youtrade.payment.util.heleket.HeleketSignatureProcessor;
import cs.youtrade.payment.util.trybit.TrybitCommunicationEndpoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static cs.youtrade.payment.trybit.TrybitTestProjects.PRIMARY;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfSystemProperty(named = "trybit.test.base-url", matches = ".+")
class TrybitApiContractTest {
    @Test
    @SuppressWarnings("unchecked")
    void routesSharedKeyHeleketCallbacksByInvoiceOwnership() throws Exception {
        String baseUrl = System.getProperty("trybit.test.base-url");
        String sharedKey = "shared-heleket-key";
        var projects = new PaymentProjects(new PaymentProjectProperties(
                new PaymentProject(new HeleketCredentials(TrybitTestProjects.PRIMARY_HELEKET.merchantId(), null), null),
                new PaymentProject(new HeleketCredentials(TrybitTestProjects.OTHER_HELEKET.merchantId(), null), null)),
                sharedKey);
        var redis = (RedisTemplate<String, String>) mock(RedisTemplate.class);
        var stream = (StreamOperations<String, String, String>) mock(StreamOperations.class);
        when(redis.<String, String>opsForStream()).thenReturn(stream);
        when(stream.add(any(MapRecord.class))).thenReturn(RecordId.of("1-0"));
        var endpoint = new HeleketCommunicationEndpoint(projects, baseUrl.replaceFirst("/trybit/v2$", "/heleket/v1"),
                "https://pay.example.com/webhook/heleket");
        var mvc = MockMvcBuilders.standaloneSetup(
                new HeleketController(new HeleketPaymentService(redis, "youtrade-payment"), projects, endpoint)).build();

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
                    new HeleketController(new HeleketPaymentService(redis, "youtrade-payment"), projects, heleket)).build();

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

            mvc.perform(post("/payment/create/trybit").param("project", TrybitTestProjects.LIS_TM)
                            .param("id", "contract-order").param("amount", "100.25"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(100.25))
                    .andExpect(jsonPath("$.url").value("https://pay.trybit.com/89UX09KA"));
            var today = java.time.LocalDate.now(java.time.ZoneOffset.UTC);
            var listed = endpoint.client.listInvoices(PRIMARY, today.minusDays(1), today, 0, 100);
            org.junit.jupiter.api.Assertions.assertEquals(1, listed.size());
            org.junit.jupiter.api.Assertions.assertEquals("contract-order", listed.getFirst().orderId());
            org.junit.jupiter.api.Assertions.assertEquals("created", listed.getFirst().status());
            org.junit.jupiter.api.Assertions.assertTrue(endpoint.client.listInvoices(PRIMARY, today.minusDays(1), today, 100, 100).isEmpty());
            mvc.perform(post("/payment/create/trybit").param("project", TrybitTestProjects.TWISTER_PAY)
                            .param("id", "second-order").param("amount", "100.25"))
                    .andExpect(status().isOk());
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
