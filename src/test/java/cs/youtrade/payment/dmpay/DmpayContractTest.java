package cs.youtrade.payment.dmpay;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.config.DmpayCredentials;
import cs.youtrade.payment.config.PaymentProject;
import cs.youtrade.payment.config.PaymentProjectProperties;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.controller.PaymentRatesController;
import cs.youtrade.payment.controller.dmpay.DmpayController;
import cs.youtrade.payment.finance.FinanceAccess;
import cs.youtrade.payment.finance.FinanceProperties;
import cs.youtrade.payment.service.dmpay.DmpayPaymentService;
import cs.youtrade.payment.service.dmpay.DmpayRates;
import cs.youtrade.payment.service.dmpay.DmpayStore;
import cs.youtrade.payment.util.dmpay.DmpayEndpoint;
import cs.youtrade.payment.util.dmpay.DmpayWebhookAuthenticator;
import org.apache.commons.codec.digest.HmacAlgorithms;
import org.apache.commons.codec.digest.HmacUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfSystemProperty(named = "dmpay.test.redis.port", matches = "[0-9]+")
public class DmpayContractTest {
    private static final String PROJECT = "twister-pay";
    private static final String ORDER = "twister-pay:order-1";
    private static final String CREATE = "/payment/create/dmpay?project=twister-pay&id=order-1&amountRub=";
    private static final String REFRESH = "/payment/refresh/dmpay?project=twister-pay&id=order-1";
    private static final String CALLBACK = "/webhook/dmpay/twister-pay";
    private static final String UUID_VALUE = "0b7c2f4e-6a1d-4f3b-9e58-3c2d1a7b9f60";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final String stream = "ps005-" + UUID.randomUUID();
    private final AtomicInteger calls = new AtomicInteger();
    private LettuceConnectionFactory factory;
    private StringRedisTemplate redis;
    private HttpServer server;
    private DmpayEndpoint endpoint;
    private MockMvc mvc;
    private volatile int response = 201;
    private volatile String current = "pending";
    private volatile String rub = "1000.00";
    private volatile String rate = "100";
    private volatile String reportedNet;
    private volatile String fee = "1";
    private volatile String maximum = "150000";
    private volatile boolean lost;

    @BeforeEach
    void start() throws IOException {
        factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration("127.0.0.1",
                Integer.getInteger("dmpay.test.redis.port")));
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/payments", this::handle);
        server.start();
        endpoint = new DmpayEndpoint("http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
        configure(true);
    }

    private void configure(boolean enabled) {
        var credentials = new DmpayCredentials(enabled, "test", "test-secret");
        var project = new PaymentProject(null, null, null, credentials);
        var projects = new PaymentProjects(new PaymentProjectProperties(project, project), "");
        assertFalse(projects.methods("lis-tm").contains(TopUpType.DMPAY));
        assertEquals(enabled, projects.methods(PROJECT).contains(TopUpType.DMPAY));
        var rates = new DmpayRates(projects, endpoint);
        var payments = new DmpayPaymentService(projects, rates, endpoint, new DmpayStore(redis, stream, 30));
        var access = new FinanceAccess(projects, new FinanceProperties(Map.of(PROJECT, "local"), null));
        mvc = MockMvcBuilders.standaloneSetup(new DmpayController(payments, new DmpayWebhookAuthenticator(projects),
                access), new PaymentRatesController(projects, null, rates)).build();
    }

    @AfterEach
    void stop() throws IOException {
        server.stop(0);
        endpoint.close();
        redis.delete(stream);
        redis.delete("{" + stream + "}:dmpay:" + ORDER);
        redis.delete("{" + stream + "}:dmpay:poll:" + ORDER);
        factory.destroy();
    }

    private void handle(HttpExchange request) throws IOException {
        try (request) {
            calls.incrementAndGet();
            int code = 200;
            String body = invoice(current);
            String path = request.getRequestURI().toString();
            if (!"Bearer test".equals(request.getRequestHeaders().getFirst("Authorization"))) {
                code = 401;
            } else if (path.endsWith("/terms")) {
                body = """
                        {"available":true,"rate":"80","min_rub":"10","max_rub":"%s"}
                        """.formatted(maximum);
            } else if ("POST".equals(request.getRequestMethod())) {
                if (response == 0) return;
                body = invoice("pending");
                var json = JSON.readTree(request.getRequestBody());
                boolean valid = ORDER.equals(request.getRequestHeaders().getFirst("Idempotency-Key"))
                        && ORDER.equals(json.path("order_id").asText()) && rub.equals(json.path("amount_rub").asText());
                code = valid ? response : 400;
            } else if (path.startsWith("/v1/payments?order_id=twister-pay%3Aorder-1")) {
                body = lost ? "{\"total\":0,\"items\":[]}" : "{\"total\":1,\"items\":[" + body + "]}";
            } else if (!path.equals("/v1/payments/" + UUID_VALUE)) {
                code = 404;
            }
            byte[] data = body.getBytes();
            request.sendResponseHeaders(code, data.length);
            request.getResponseBody().write(data);
        }
    }

    private String invoice(String state) {
        var amount = new BigDecimal(rub);
        var payout = amount.subtract(new BigDecimal(fee));
        var net = reportedNet == null ? payout.divide(new BigDecimal(rate), 2, RoundingMode.DOWN)
                : new BigDecimal(reportedNet);
        return String.format("""
                {"id":"%s","order_id":"%s","status":"%s","amount_rub":"%s","fee_rub":"%s",
                "payout_rub":"%s","rate":"%s","amount_usdt":"%s","payment_url":"https://example.org/pay",
                "created_at":"2026-01-01T10:00:00Z","expires_at":"2099-01-01T11:00:00Z",
                "paid_at":%s}
                """, UUID_VALUE, ORDER, state, rub, fee, payout, rate, net, paymentDate(state));
    }

    private String paymentDate(String state) {
        return state.equals("paid") || state.equals("credited") ? "\"2026-01-01T10:05:00Z\"" : "null";
    }

    private ResultActions send(String state) throws Exception {
        String body = String.format("""
                {"event":"payment.%s","id":"%s","payment":%s}
                """, state, UUID.randomUUID(), invoice(state));
        String sign = new HmacUtils(HmacAlgorithms.HMAC_SHA_256, "test-secret").hmacHex(body);
        return mvc.perform(post(CALLBACK).contentType("application/json").content(body)
                .header("X-DMpay-Signature", sign));
    }

    private void create() throws Exception {
        mvc.perform(post(CREATE + rub)).andExpect(status().isOk()).andExpect(jsonPath("$.amount").isNumber())
                .andExpect(jsonPath("$.type").value("DMPAY")).andExpect(jsonPath("$.quote.rate").value(0.01));
    }

    @Test
    void quoteIsIndicativeAndCached() throws Exception {
        String url = "/payment/rates?project=twister-pay&provider=DMPAY&method=SBP";
        mvc.perform(get(url)).andExpect(jsonPath("$[0].rate").value(0.0125));
        create();
        assertEquals(2, calls.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.00", "150000.00", "1000.01"})
    void acceptsLimitsAndKopecks(String amount) throws Exception {
        rub = amount;
        create();
    }

    @ParameterizedTest
    @ValueSource(strings = {"9.99", "150000.01", "20.001", "20&method=CARD"})
    void rejectsInvalidRequests(String amount) throws Exception {
        mvc.perform(post(CREATE + amount)).andExpect(status().isBadRequest());
        assertTrue(calls.get() <= 1);
    }

    @Test
    void issuedBeforeUpgradeKeepsOriginalCalculationAndRedisBinding() throws Exception {
        rate = "7";
        mvc.perform(post(CREATE + rub)).andExpect(status().isOk());
        var key = "{" + stream + "}:dmpay:" + ORDER;
        var saved = redis.opsForValue().get(key);
        var original = saved.replace(",\"calculation\":\"V2\"", "");
        assertFalse(saved.equals(original));
        redis.opsForValue().set(key, original);
        mvc.perform(post(CREATE + rub)).andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(142.857142857143));
        send("paid").andExpect(status().isOk());
        send("paid").andExpect(status().isOk());
        var events = redis.opsForStream().range(stream, Range.unbounded());
        assertEquals(1, events.size());
        var paid = JSON.readTree(events.getFirst().getValue().get("payload").toString());
        assertEquals("142.857142857143", paid.at("/finance/customerAmount/amountUsd").asText());
        assertEquals("0.142857142857142857", paid.at("/finance/conversion/rate").asText());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 11, 40})
    void trailingZerosBeyondAccountingScaleKeepTheSameSettlement(int zeros) throws Exception {
        rate = "7";
        reportedNet = "142.71428571428571428571";
        mvc.perform(post(CREATE + rub)).andExpect(status().isOk());
        String original = reportedNet;
        reportedNet = original + "0".repeat(zeros);
        send("credited").andExpect(status().isOk());
        current = "credited";
        mvc.perform(post(REFRESH).header("Authorization", "Bearer local")).andExpect(status().isOk());
        reportedNet = original;
        send("credited").andExpect(status().isOk());
        var events = redis.opsForStream().range(stream, Range.unbounded());
        assertEquals(1, events.size());
        var paid = JSON.readTree(events.getFirst().getValue().get("payload").toString());
        assertEquals(original, paid.at("/finance/merchantAmount/amount").asText());
    }

    private void configureLargeValuation() {
        rub = "10000000.00";
        maximum = rub;
        fee = "9999999.99";
        rate = "1E-13";
    }

    @Test
    void legacyValuationOutsideV2RangeSurvivesWebhookAndRefresh() throws Exception {
        configureLargeValuation();
        var legacy = String.format("""
                ISSUED
                {"id":"%s","amount":10000000.00,"fee":9999999.99,"net":100000000000.00,"rate":1E-13,"created":"2026-01-01T10:00:00Z","expires":"2099-01-01T11:00:00Z"}""", UUID_VALUE);
        redis.opsForValue().set("{" + stream + "}:dmpay:" + ORDER, legacy);
        current = "credited";
        send(current).andExpect(status().isOk());
        mvc.perform(post(REFRESH).header("Authorization", "Bearer local")).andExpect(status().isOk());
        var events = redis.opsForStream().range(stream, Range.unbounded());
        assertEquals(1, events.size());
        var paid = JSON.readTree(events.getFirst().getValue().get("payload").toString());
        assertEquals("100000000000000000000", paid.at("/finance/customerAmount/amountUsd").asText());
    }

    @Test
    void newValuationOutsideV2RangeNeverBindsInvoice() throws Exception {
        configureLargeValuation();
        mvc.perform(post(CREATE + rub)).andExpect(status().isBadGateway());
        assertEquals("INTENT\n" + rub, redis.opsForValue().get("{" + stream + "}:dmpay:" + ORDER));
        assertEquals(0L, redis.opsForStream().size(stream));
    }

    @Test
    void preservesFractionalCentsOnCreditedDelivery() throws Exception {
        rate = "7";
        reportedNet = "142.71428571428571428571";
        mvc.perform(post(CREATE + rub)).andExpect(status().isOk());
        send("credited").andExpect(status().isOk());
        send("credited").andExpect(status().isOk());
        var events = redis.opsForStream().range(stream, Range.unbounded());
        assertEquals(1, events.size());
        var event = JSON.readTree(events.getFirst().getValue().get("payload").toString());
        assertEquals(reportedNet, event.at("/finance/merchantAmount/amount").asText());
        assertEquals(reportedNet, event.at("/finance/merchantAmount/amountUsd").asText());
    }

    @ParameterizedTest
    @ValueSource(strings = {"142.71428571428571428570", "142.71428571428571428572", "142.714285714285714285714"})
    void rejectsIncorrectOrOversizedSettlement(String value) throws Exception {
        rate = "7";
        reportedNet = value;
        mvc.perform(post(CREATE + rub)).andExpect(status().isBadGateway());
    }

    @Test
    void preservesAccountingPrecisionAcrossCheckoutAndPayment() throws Exception {
        rate = "3.00000000000000000001";
        var reader = JSON.reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
        var response = mvc.perform(post(CREATE + rub)).andExpect(status().isOk()).andReturn().getResponse();
        var checkout = reader.readTree(response.getContentAsString());
        var usd = "333.33333333333333333222";
        var quote = "0.33333333333333333333";
        assertEquals(usd, checkout.path("amount").asText());
        assertEquals(quote, checkout.at("/quote/rate").asText());
        send("paid").andExpect(status().isOk());
        var events = redis.opsForStream().range(stream, Range.unbounded());
        var paid = reader.readTree(events.getFirst().getValue().get("payload").toString());
        assertEquals(usd, paid.path("amount").asText());
        assertEquals(usd, paid.at("/finance/customerAmount/amountUsd").asText());
        assertEquals(quote, paid.at("/finance/conversion/rate").asText());
        assertEquals("332.99", paid.at("/finance/expectedMerchantAmount/amount").asText());
    }

    @Test
    void latePaymentAndSettlementPublishOneCredit() throws Exception {
        create();
        configure(false);
        mvc.perform(post(CREATE + rub)).andExpect(status().isServiceUnavailable());
        send("expired").andExpect(status().isOk());
        send("paid").andExpect(status().isOk());
        send("paid").andExpect(status().isOk());
        send("credited").andExpect(status().isOk());
        var events = redis.opsForStream().range(stream, Range.unbounded());
        assertEquals(2, events.size());
        var paid = JSON.readTree(events.getLast().getValue().get("payload").toString());
        assertEquals("COMPLETED", paid.path("status").asText());
        assertEquals(10, paid.path("amount").asInt());
        assertEquals("9.99", paid.at("/finance/expectedMerchantAmount/amount").asText());
        assertEquals("1", paid.at("/finance/fees/0/amount").asText());
        assertFalse(paid.has("receivedAmountUsd"));
        assertFalse(paid.path("finance").has("movementId"));
        var schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(JSON.readTree(Path.of("docs/tasks/PS-001/api/payment-event.schema.json").toFile()));
        assertTrue(schema.validate(paid).isEmpty());
    }

    @Test
    void firstCreditedIsConfirmed() throws Exception {
        create();
        send("credited").andExpect(status().isOk());
        send("paid").andExpect(status().isOk());
        var events = redis.opsForStream().range(stream, Range.unbounded());
        assertEquals(1, events.size());
        var paid = JSON.readTree(events.getFirst().getValue().get("payload").toString());
        assertEquals("CREDIT", paid.at("/finance/kind").asText());
        assertEquals("9.99", paid.at("/finance/merchantAmount/amount").asText());
    }

    @Test
    void rejectsUntrustedAndMismatchedPayments() throws Exception {
        create();
        mvc.perform(post(CALLBACK).content("invalid").header("X-DMpay-Signature", "0".repeat(64)))
                .andExpect(status().isUnauthorized());
        rub = "999.00";
        send("paid").andExpect(status().isBadRequest());
        mvc.perform(post(CREATE + rub)).andExpect(status().isConflict());
        assertFalse(redis.hasKey(stream));
    }

    @Test
    void refreshAndWebhookRaceAndDispute() throws Exception {
        create();
        current = "paid";
        mvc.perform(post(REFRESH)).andExpect(status().isUnauthorized());
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var webhook = executor.submit(() -> send("paid").andExpect(status().isOk()));
            mvc.perform(post(REFRESH).header("Authorization", "Bearer local")).andExpect(status().isOk());
            webhook.get();
        }
        mvc.perform(post(REFRESH).header("Authorization", "Bearer local")).andExpect(status().isTooManyRequests());
        send("cancelled").andExpect(status().isOk());
        assertEquals(1L, redis.opsForStream().size(stream));
        assertTrue(redis.opsForValue().get("{" + stream + "}:dmpay:" + ORDER).startsWith("disputed"));
    }

    @Test
    void failedAppendCanBeRetried() throws Exception {
        create();
        redis.opsForValue().set(stream, "wrong type");
        send("paid").andExpect(status().isServiceUnavailable());
        redis.delete(stream);
        send("paid").andExpect(status().isOk());
        assertEquals(1L, redis.opsForStream().size(stream));
    }

    @ParameterizedTest
    @ValueSource(ints = {409, 502})
    void restoresResultFromOrder(int code) throws Exception {
        response = code;
        create();
        assertEquals(4, calls.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"paid", "credited"})
    void refreshKeepsConfirmedStateOnDispute(String first) throws Exception {
        create();
        send(first).andExpect(status().isOk());
        current = "cancelled";
        mvc.perform(post(REFRESH).header("Authorization", "Bearer local")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.providerStatus").value("cancelled"));
        assertTrue(redis.opsForValue().get("{" + stream + "}:dmpay:" + ORDER).startsWith("disputed"));
        assertEquals(1L, redis.opsForStream().size(stream));
    }

    @Test
    void pendingRefreshCannotReversePayment() throws Exception {
        create();
        send("paid").andExpect(status().isOk());
        mvc.perform(post(REFRESH).header("Authorization", "Bearer local")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.providerStatus").value("pending"));
        assertEquals(1L, redis.opsForStream().size(stream));
    }

    @Test
    void lostConnectionThenReplayedCreationChecksCurrentStatus() throws Exception {
        response = 0;
        lost = true;
        mvc.perform(post(CREATE + rub)).andExpect(status().isBadGateway());
        response = 201;
        current = "cancelled";
        mvc.perform(post(CREATE + rub)).andExpect(status().isConflict());
        var events = redis.opsForStream().range(stream, Range.unbounded());
        assertEquals(1, events.size());
        var cancelled = JSON.readTree(events.getFirst().getValue().get("payload").toString());
        assertEquals("CANCELLED", cancelled.path("status").asText());
        assertFalse(cancelled.has("paidAt"));
    }

    @Test
    void refreshRecoversLostResponse() throws Exception {
        response = 502;
        lost = true;
        mvc.perform(post(CREATE + rub)).andExpect(status().isBadGateway());
        lost = false;
        current = "paid";
        mvc.perform(post(REFRESH).header("Authorization", "Bearer local")).andExpect(status().isOk());
        assertEquals(1L, redis.opsForStream().size(stream));
    }

    @ParameterizedTest
    @ValueSource(ints = {422, 429, 503})
    void mapsProviderErrors(int code) throws Exception {
        response = code;
        int expected = code == 422 ? 400 : 503;
        mvc.perform(post(CREATE + rub)).andExpect(status().is(expected));
    }
}
