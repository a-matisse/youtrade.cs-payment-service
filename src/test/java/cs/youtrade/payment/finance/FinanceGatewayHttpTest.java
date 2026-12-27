package cs.youtrade.payment.finance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import cs.youtrade.payment.config.*;
import cs.youtrade.payment.controller.FinanceV2Controller;
import cs.youtrade.payment.finance.provider.*;
import cs.youtrade.payment.util.dmpay.DmpayEndpoint;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import cs.youtrade.payment.util.trybit.TrybitCommunicationEndpoint;
import cs.youtrade.payment.util.platega.PlategaCommunicationEndpoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

public class FinanceGatewayHttpTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, JsonSchema> CONTRACTS = new ConcurrentHashMap<>();
    private static final String LIS = "lis-tm";
    private static final String TWISTER = "twister-pay";
    private static final String ROOT = "/payment/finance/";
    private static final String STARS = "/internal/finance/telegram/stars";
    private static final String ID = "ad16645b-62ef-4bb9-baba-539018f1feb9";
    private final Map<String, String> responses = new ConcurrentHashMap<>();
    private final AtomicInteger calls = new AtomicInteger();
    private final ExecutorService handlers = Executors.newVirtualThreadPerTaskExecutor();
    private HttpServer server;
    private MockMvc mvc;
    private FinanceGateway gateway;
    private DmpayEndpoint dm;
    private HeleketCommunicationEndpoint heleket;
    private TrybitCommunicationEndpoint trybit;
    private PlategaCommunicationEndpoint platega;
    private StarsSource stars;

    @BeforeAll
    static void contracts() throws IOException {
        var api = JSON.readTree(Path.of("docs/tasks/PS-008/api/finance.openapi.json").toFile());
        var factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
        api.path("paths").fields().forEachRemaining(entry -> {
            var response = entry.getValue().at("/get/responses/200/content/application~1json");
            var definition = response.path("schema").deepCopy();
            ((ObjectNode) definition).set("components", api.path("components"));
            var schema = factory.getSchema(definition);
            CONTRACTS.put(entry.getKey(), schema);
            for (var example : response.path("examples")) {
                var issues = schema.validate(example.path("value"));
                assertTrue(issues.isEmpty(), issues::toString);
            }
        });
    }

    @BeforeEach
    void setup() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(handlers);
        server.createContext("/", this::reply);
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        var first = new PaymentProject(new HeleketCredentials("merchant", "key"),
                new TrybitCredentials("shop", "token", "secret"),
                new PlategaCredentials(UUID.fromString(ID), "platega", null, null));
        var second = new PaymentProject(new HeleketCredentials("second", "another"), null, null,
                new DmpayCredentials(false, "dm-token", "webhook"));
        var projects = new PaymentProjects(new PaymentProjectProperties(first, second), "");
        var config = new FinanceProperties(Map.of(LIS, "alpha", TWISTER, "beta"), "a".repeat(32));
        var wallets = new FinanceWallets(Map.of(LIS, "merchant"), Map.of(LIS, "payout"),
                Map.of(LIS, "shop"), Map.of(LIS, ID), "42", "dm-read", "55", url, "internal");
        dm = new DmpayEndpoint(url);
        heleket = new HeleketCommunicationEndpoint(projects, url, url);
        trybit = new TrybitCommunicationEndpoint(url);
        platega = new PlategaCommunicationEndpoint(url, url);
        stars = new StarsSource(wallets);
        gateway = new FinanceGateway(List.of(new DmpaySource(projects, wallets, dm), stars,
                new HeleketSource(new HeleketFinanceProvider(heleket, projects), heleket, projects, wallets),
                new TrybitSource(new TrybitFinanceProvider(trybit, projects), trybit, projects, wallets),
                new PlategaSource(platega, projects, wallets)), new FinanceCursorCodec(config));
        mvc = MockMvcBuilders.standaloneSetup(new FinanceV2Controller(new FinanceAccess(projects, config), gateway)).build();
    }

    @AfterEach
    void close() throws IOException {
        gateway.close();
        stars.close();
        dm.close();
        heleket.close();
        trybit.close();
        platega.close();
        server.stop(0);
        handlers.shutdownNow();
    }

    private void reply(HttpExchange exchange) throws IOException {
        calls.incrementAndGet();
        String path = exchange.getRequestURI().getPath();
        var headers = exchange.getRequestHeaders();
        var auth = headers.getFirst("Authorization");
        String response = responses.getOrDefault(path, "404");
        if (path.startsWith(STARS) && !"Bearer internal".equals(auth)
                || path.equals("/me") && !"Bearer dm-read".equals(auth)
                || path.startsWith("/merchant/") && !"Token token".equals(auth)
                || path.equals("/balance/all") && !ID.equals(headers.getFirst("X-MerchantId"))
                || path.equals("/payout/list") && !"merchant".equals(headers.getFirst("merchant"))) response = "403";
        if ("timeout".equals(response)) {
            try {
                Thread.sleep(22000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            response = "503";
        }
        int status = response.matches("[0-9]{3}") ? Integer.parseInt(response) : 200;
        if (path.equals("/payments") && "Bearer dm-token".equals(auth) && "POST".equals(exchange.getRequestMethod())) {
            status = 201;
        }
        if (status == 429) exchange.getResponseHeaders().add("Retry-After", "75");
        if (status == 302) exchange.getResponseHeaders().add("Location", "/secret");
        var bytes = response.getBytes(StandardCharsets.UTF_8);
        try (exchange) {
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    private MockHttpServletRequestBuilder request(String path, String project) {
        String token = LIS.equals(project) ? "alpha" : "beta";
        return get(ROOT + path).param("project", project).header("Authorization", "Bearer " + token);
    }

    private MockHttpServletRequestBuilder history(String provider) {
        String project = "DMPAY".equals(provider) ? TWISTER : LIS;
        return request("v2/movements", project).param("provider", provider)
                .param("from", "2026-12-01").param("to", "2026-12-31");
    }

    private JsonNode read(MockHttpServletRequestBuilder request) throws Exception {
        var result = mvc.perform(request).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        var body = result.andReturn().getResponse().getContentAsString();
        assertFalse(body.contains("private-value"));
        var data = JSON.readTree(body);
        var path = result.andReturn().getRequest().getRequestURI();
        var issues = CONTRACTS.get(path).validate(data);
        assertTrue(issues.isEmpty(), issues::toString);
        return data;
    }

    @Test
    void projectScopeAndUnknownParametersFailBeforeExternalRequests() throws Exception {
        mvc.perform(get(ROOT + "capabilities")).andExpect(status().isUnauthorized());
        mvc.perform(get(ROOT + "balances").param("project", TWISTER).header("Authorization", "Bearer alpha"))
                .andExpect(status().isForbidden());
        mvc.perform(history("TRYBIT").param("accountId", "someone")).andExpect(status().isBadRequest());
        mvc.perform(history("TRYBIT").param("kind", "CREDIT", "OTHER")).andExpect(status().isBadRequest());
        mvc.perform(history("TRYBIT").param("extra", "x")).andExpect(status().isBadRequest());
        var capabilities = read(request("capabilities", LIS));
        assertEquals(5, capabilities.size());
        assertEquals("NOT_SUPPORTED", capabilities.get(0).path("balance").asText());
        var second = read(request("balances", TWISTER).param("provider", "HELEKET")).get(0);
        assertEquals("RESTRICTED", second.path("status").asText());
        assertTrue(second.path("balances").isEmpty());
        assertEquals("UNVERIFIED", read(history("PLATEGA")).path("status").asText());
        assertEquals("UNVERIFIED", read(history("TRYBIT").param("kind", "WITHDRAWAL")).path("status").asText());
        assertEquals(0, calls.get());
    }

    @Test
    void partialBalancesPreserveCurrenciesZeroAndUnknownWithoutPersonalWallet() throws Exception {
        responses.put("/balance", """
                {"state":0,"result":[{"balance":{"merchant":[{"currency_code":"USDT","balance":"0"},
                 {"currency_code":"ETH","balance":"0.00000000000000000001"}],"user":[{"balance":"private-value"}]}}]}
                """);
        responses.put("/balance/all", """
                [{"currency":"USDT","amount":"50","frozenBalance":"8"}]
                """);
        responses.put("/merchant/wallet/balance/all", """
                {"status":"success","result":[{"currency":{"code":"USDT_TRC20","obj_network":{"code":"TRON"}},
                "balance_crypto":10.05,"available_balance":9.8}]}
                """);
        responses.put(STARS + "/balance", "429");
        var rows = read(request("balances", LIS));
        assertEquals("0", rows.at("/1/balances/0/total").asText());
        assertTrue(rows.at("/1/balances/0/withdrawable").isNull());
        assertEquals("0.00000000000000000001", rows.at("/1/balances/1/total").asText());
        assertEquals("8", rows.at("/2/balances/0/frozen").asText());
        assertEquals("TEMPORARILY_UNAVAILABLE", rows.at("/3/status").asText());
        assertEquals(75, rows.at("/3/retryAfterSeconds").asInt());
        assertEquals("9.8", rows.at("/4/balances/0/withdrawable").asText());
        mvc.perform(history("TELEGRAM")).andExpect(status().isTooManyRequests());
        assertEquals(4, calls.get());
    }

    @Test
    void noRedirectAndNoRoundingOfMalformedBalance() throws Exception {
        responses.put("/balance/all", "302");
        var request = request("balances", LIS).param("provider", "PLATEGA");
        assertEquals("TEMPORARILY_UNAVAILABLE", read(request).at("/0/status").asText());
        assertEquals(1, calls.get());
        responses.put("/balance/all", """
                [{"currency":"USDT","amount":"0.000000000000000000001"}]
                """);
        assertEquals("TEMPORARILY_UNAVAILABLE", read(request).at("/0/status").asText());
        responses.put("/balance/all", "[]");
        assertEquals("AVAILABLE", read(request).at("/0/status").asText());
    }

    @Test
    void payoutPaginationUsesCreationWindowAndStableIdentityAcrossStatusChanges() throws Exception {
        responses.put("/payment/list", """
                {"state":0,"result":{"items":[],"paginate":{"nextCursor":null}}}
                """);
        var page = read(history("HELEKET").param("direction", "OUT").param("limit", "1"));
        assertTrue(page.path("items").isEmpty());
        assertTrue(page.path("hasMore").asBoolean());
        assertEquals("2026-12-01", page.at("/window/from").asText());
        String cursor = page.path("nextCursor").asText();
        mvc.perform(history("HELEKET").param("cursor", cursor)).andExpect(status().isBadRequest());
        var request = history("HELEKET").param("direction", "OUT").param("limit", "1").param("cursor", cursor);
        String payouts = """
                {"state":0,"result":{"merchant_uuid":"merchant","items":[
                 {"uuid":"nov","created_at":"2026-12-01T02:59:59+03:00","status":"paid","is_final":true},
                 {"uuid":"p","amount":"5","currency":"USDT","address":"private-value","status":"process",
                 "is_final":false,"created_at":"2026-12-01T03:00:00+03:00"},
                 {"uuid":"f","amount":"7","currency":"USDT","status":"fail","is_final":true,
                 "created_at":"2026-12-31T23:59:59Z"}],"paginate":{"nextCursor":null}}}
                """;
        responses.put("/payout/list", payouts);
        var pending = read(request);
        assertEquals("PENDING", pending.at("/items/0/status").asText());
        responses.put("/payout/list", payouts.replace("process", "paid").replace("false", "true"));
        var paid = read(request);
        responses.put("/payment/list", "503");
        var onlyPayouts = read(history("HELEKET").param("kind", "WITHDRAWAL"));
        assertEquals("PAYOUTS", onlyPayouts.path("stream").asText());
        assertEquals(pending.at("/items/0/movementId"), paid.at("/items/0/movementId"));
        assertEquals("5", paid.at("/items/0/recipient/amount").asText());
        assertTrue(paid.at("/items/0/actual").isNull());
        String within = paid.path("nextCursor").asText();
        var continuation = history("HELEKET").param("direction", "OUT").param("limit", "1").param("cursor", within);
        var failed = read(continuation);
        assertEquals("FAILED", failed.at("/items/0/status").asText());
        assertFalse(failed.path("hasMore").asBoolean());
        responses.put("/payout/list", payouts.replace("\"nov\"", "\"changed\""));
        mvc.perform(continuation).andExpect(status().isBadRequest());
        responses.put("/payout/list", payouts.replace(":\"merchant\"", ":\"wrong\""));
        mvc.perform(request).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.status").value("RESTRICTED"));
    }

    @Test
    void trybitNetAndMerchantFeesAreSeparateFromNominalAndClientPayment() throws Exception {
        responses.put("/invoice/merchant/list", """
                {"status":"success","all_count":1,"result":[
                {"uuid":"id","order_id":"order","amount_in_fiat":"10","fiat_currency":"USD","amount_usd":"10","created":"2026-12-31 23:59:59",
                "date_finished":"2027-01-01 00:00:10","status":"paid","amount_paid":"11",
                "received":"9","currency":{"code":"USDT"},"fee":"2","side_commission":"merchant",
                "side_commission_cc":"client"}]}
                """);
        var row = read(history("TRYBIT")).at("/items/0");
        assertEquals("10", row.at("/original/amount").asText());
        assertEquals("11", row.at("/customer/amount").asText());
        assertEquals("9", row.at("/actual/amount").asText());
        assertEquals("2", row.at("/fees/0/amount").asText());
        assertEquals("2027-01-01T00:00:10Z", row.path("occurredAt").asText());
    }

    @Test
    void dmpayChecksOwnerAndSeparatesHoldFromBalance() throws Exception {
        responses.put("/me", """
                {"user":{"id":43}}
                """);
        var request = request("balances", TWISTER).param("provider", "DMPAY");
        assertEquals("RESTRICTED", read(request).at("/0/status").asText());
        assertEquals(1, calls.get());
        responses.put("/me", """
                {"user":{"id":42}}
                """);
        responses.put("/payments/balance", """
                {"balance":"12.03456","hold_usdt":"1.00001"}
                """);
        var balance = read(request).at("/0/balances/0");
        assertEquals("12.03456", balance.path("total").asText());
        assertEquals("1.00001", balance.path("pending").asText());
        assertEquals("PENDING_EXCLUDED", balance.path("composition").asText());
    }

    @Test
    void dmpayHoldBecomesCreditWithSameIdAndSeparateExecutionDate() throws Exception {
        responses.put("/me", """
                {"user":{"id":42}}
                """);
        String payment = """
                {"offset":0,"total":1,"items":[{"id":"%s","order_id":"twister-pay:42","amount_rub":"100",
                "fee_rub":"2","payout_rub":"98","rate":"100","amount_usdt":"0.98","status":"paid",
                "created_at":"2026-12-31T23:40:00Z","expires_at":"2027-01-01T00:40:00Z",
                "paid_at":"2026-12-31T23:45:00Z","credited_at":"2027-01-02T00:00:00Z"}]}
                """.formatted(ID);
        responses.put("/payments", payment);
        var held = read(history("DMPAY")).at("/items/0");
        assertEquals("HELD", held.path("status").asText());
        assertEquals("100", held.at("/original/amount").asText());
        assertTrue(held.path("customer").isNull());
        assertTrue(held.path("actual").isNull());
        assertTrue(held.path("occurredAt").isNull());
        responses.put("/payments", payment.replace("\"paid\"", "\"credited\""));
        var credit = read(history("DMPAY")).at("/items/0");
        assertEquals(held.path("movementId"), credit.path("movementId"));
        assertTrue(credit.path("customer").isNull());
        assertEquals("0.98", credit.at("/actual/amount").asText());
        assertEquals(held.path("expected"), credit.path("actual"));
        assertEquals("2027-01-02T00:00:00Z", credit.path("occurredAt").asText());
    }

    @Test
    void negativeAdjustmentAndPurchaseAreNotWithdrawalsAndDepositIsEvidenceOnly() throws Exception {
        responses.put("/me", """
                {"user":{"id":42}}
                """);
        responses.put("/payments", """
                {"offset":0,"total":0,"items":[]}
                """);
        responses.put("/transactions", """
                {"offset":0,"total":3,"items":[
                {"id":"a","type":"adjustment","amount_usdt":"-2","status":"completed","created_at":"2026-12-10T00:00:00Z"},
                {"id":"b","type":"deposit","amount_usdt":"3","status":"completed","created_at":"2026-12-10T00:00:00Z"},
                {"id":"c","type":"order","amount_usdt":"4","charged_usdt":"3.9","status":"completed",
                "steam_login":"private-value","created_at":"2026-12-10T00:00:00Z"}]}
                """);
        String cursor = read(history("DMPAY")).path("nextCursor").asText();
        var rows = read(history("DMPAY").param("cursor", cursor)).path("items");
        assertEquals("OUT", rows.at("/0/direction").asText());
        assertEquals("ADJUSTMENT", rows.at("/0/kind").asText());
        assertEquals("2", rows.at("/0/actual/amount").asText());
        assertTrue(rows.at("/1/actual").isNull());
        assertEquals("PURCHASE", rows.at("/2/kind").asText());
        assertEquals("3.9", rows.at("/2/actual/amount").asText());
    }

    @Test
    void starsDistinguishRefundAndReversalFromOriginalWithSameId() throws Exception {
        responses.put(STARS + "/balance", """
                {"botId":"55","amount":0,"nanostarAmount":1}
                """);
        var balance = read(request("balances", LIS).param("provider", "TELEGRAM"));
        assertEquals("0.000000001", balance.at("/0/balances/0/total").asText());
        String items = """
                {"botId":"55","offset":0,"nextOffset":5,"items":[
                {"id":"s","direction":"IN","partner":"invoice_payment","status":"posted"},
                {"id":"s","direction":"OUT","partner":"invoice_payment","status":"posted"},
                {"id":"f","direction":"OUT","partner":"fragment","status":"failed"},
                {"id":"f","direction":"IN","partner":"fragment","status":"posted"},
                {"id":"p","direction":"OUT","partner":"fragment","status":"succeeded"}]}
                """.replace("\"direction\"", """
                        "amount":2,"nanostarAmount":333,"createdAt":"2026-12-07T00:00:00Z","direction"
                        """);
        responses.put(STARS + "/transactions", items);
        var page = read(history("TELEGRAM"));
        var rows = page.path("items");
        assertNotEquals(rows.at("/0/movementId"), rows.at("/1/movementId"));
        assertEquals("REFUND", rows.at("/1/kind").asText());
        assertEquals("FAILED", rows.at("/2/status").asText());
        assertEquals(rows.at("/3/actual"), rows.at("/2/actual"));
        assertEquals(rows.at("/3/sourceId"), rows.at("/2/sourceId"));
        assertEquals("WITHDRAWAL_REVERSAL", rows.at("/3/kind").asText());
        assertEquals("2.000000333", rows.at("/4/actual/amount").asText());
        responses.put(STARS + "/transactions", """
                {"botId":"55","offset":5,"nextOffset":null,"items":[]}
                """);
        var last = read(history("TELEGRAM").param("cursor", page.path("nextCursor").asText()));
        assertFalse(last.path("hasMore").asBoolean());
    }

    @Test
    void retryAfterBlocksRepeatedCallsToSameAccount() throws Exception {
        responses.put(STARS + "/transactions", "429");
        mvc.perform(history("TELEGRAM")).andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "75"));
        mvc.perform(history("TELEGRAM")).andExpect(status().isTooManyRequests());
        assertEquals(1, calls.get());
    }

    @Test
    void dmpayReadQuotaCannotBlockPaymentCreationOrRecovery() throws Exception {
        var config = new FinanceWallets(null, null, null, null, "42", "dm-token", null, null, null);
        assertFalse(config.independentDmpayKey("dm-token"));
        var payment = new DmpayCredentials(true, "dm-token", "secret");
        responses.put("/me", "429");
        mvc.perform(history("DMPAY")).andExpect(status().isTooManyRequests());
        responses.put("/payments", """
                {"total":1,"items":[{"order_id":"twister-pay:1","id":"payment"}]}
                """);
        assertEquals("payment", dm.lookup(payment, "twister-pay:1").id());
        responses.put("/payments", """
                {"order_id":"twister-pay:2","id":"new"}
                """);
        assertEquals("new", dm.create(payment, "twister-pay:2", BigDecimal.TEN).id());
        mvc.perform(history("DMPAY")).andExpect(status().isTooManyRequests());
        assertEquals(3, calls.get());
    }

    @Test
    void starsSignedBalanceIncludesNegativeNanostarsButRejectsMixedSigns() throws Exception {
        var request = request("balances", LIS).param("provider", "TELEGRAM");
        String format = """
                {"botId":"55","amount":%d,"nanostarAmount":%d}
                """;
        responses.put(STARS + "/balance", format.formatted(-3, -5));
        assertEquals("-3.000000005", read(request).at("/0/balances/0/total").asText());
        responses.put(STARS + "/balance", format.formatted(0, -1));
        assertEquals("-0.000000001", read(request).at("/0/balances/0/total").asText());
        responses.put(STARS + "/balance", format.formatted(0, 0));
        assertEquals("0", read(request).at("/0/balances/0/total").asText());
        responses.put(STARS + "/balance", format.formatted(-1, 1));
        assertEquals("TEMPORARILY_UNAVAILABLE", read(request).at("/0/status").asText());
    }

    @Test
    void failedFragmentAndSeparateReversalReconcileAcrossWindows() throws Exception {
        String row = """
                {"botId":"55","offset":%d,"nextOffset":%s,"items":[{"id":"pair","amount":4,"nanostarAmount":1,
                 "partner":"fragment","direction":"%s","status":"%s","createdAt":"%s"}]}
                """;
        String path = STARS + "/transactions";
        responses.put(path, row.formatted(0, "1", "OUT", "pending", "2026-12-31T23:59:59Z"));
        var pending = read(history("TELEGRAM")).at("/items/0");
        assertTrue(pending.path("actual").isNull());
        responses.put(path, row.formatted(0, "1", "OUT", "failed", "2026-12-31T23:59:59Z"));
        var failed = read(history("TELEGRAM")).at("/items/0");
        assertEquals(pending.path("movementId"), failed.path("movementId"));
        assertEquals(failed, read(history("TELEGRAM")).at("/items/0"));
        var january = request("v2/movements", LIS).param("provider", "TELEGRAM")
                .param("from", "2027-01-01").param("to", "2027-01-31");
        var next = read(january).path("nextCursor").asText();
        responses.put(path, row.formatted(1, "null", "IN", "posted", "2027-01-01T00:00:00Z"));
        var reversed = read(january.param("cursor", next)).at("/items/0");
        assertEquals("WITHDRAWAL_REVERSAL", reversed.path("kind").asText());
        assertEquals(failed.path("sourceId"), reversed.path("sourceId"));
        assertNotEquals(failed.path("movementId"), reversed.path("movementId"));
        assertEquals("4.000000001", failed.at("/actual/amount").asText());
        assertEquals(failed.path("actual"), reversed.path("actual"));
    }

    @Test
    void heleketInvoiceRefundHasItsOwnStableIdentityAndUnknownDebit() throws Exception {
        String history = """
                {"state":0,"result":{"items":[{"uuid":"original","order_id":"order","payer_currency":"USDT",
                  "merchant_amount":"4","created_at":"2026-12-01T00:00:00Z","status":"%s"}],"paginate":{}}}
                """;
        responses.put("/payment/list", history.formatted("paid"));
        var credit = read(history("HELEKET")).at("/items/0");
        String refundId = null;
        for (var entry : Map.of("refund_process", "PENDING", "refund_fail", "FAILED", "refund_paid", "SUCCEEDED").entrySet()) {
            responses.put("/payment/list", history.formatted(entry.getKey()));
            var refund = read(history("HELEKET").param("kind", "REFUND")).at("/items/0");
            assertEquals(entry.getValue(), refund.path("status").asText());
            assertEquals("OUT", refund.path("direction").asText());
            assertTrue(refund.path("actual").isNull());
            assertEquals(credit.path("sourceId"), refund.path("sourceId"));
            assertNotEquals(credit.path("movementId"), refund.path("movementId"));
            if (refundId == null) refundId = refund.path("movementId").asText();
            assertEquals(refundId, refund.path("movementId").asText());
        }
    }

    @Test
    void trybitKeepsOriginalFiatAndRecognizesPaymentStates() throws Exception {
        String format = """
                {"status":"success","all_count":1,"result":[{"uuid":"t","amount_usd":"105","status":"%s",
                  "created":"2026-12-01 00:00:00"%s}]}
                """;
        for (var raw : List.of("created", "partial", "canceled", "failed")) {
            responses.put("/invoice/merchant/list", format.formatted(raw, ",\"amount_in_fiat\":100,\"fiat_currency\":\"EUR\""));
            var item = read(history("TRYBIT")).at("/items/0");
            String expected = switch (raw) {
                case "failed" -> "FAILED";
                case "canceled" -> "CANCELLED";
                default -> "PENDING";
            };
            assertEquals(raw, item.path("providerStatus").asText());
            assertTrue(item.path("actual").isNull());
            assertEquals(expected, item.path("status").asText());
            assertEquals("EUR", item.at("/original/currency").asText());
            assertEquals("100", item.at("/original/amount").asText());
            assertEquals("105", item.at("/original/amountUsd").asText());
        }
        responses.put("/invoice/merchant/list", format.formatted("created", ""));
        assertTrue(read(history("TRYBIT")).at("/items/0/original").isNull());
    }

    @Test
    void slowProviderTimesOutWithoutDiscardingOtherBalances() throws Exception {
        responses.put(STARS + "/balance", "timeout");
        responses.put("/balance/all", "[]");
        var snapshot = read(request("balances", LIS));
        assertEquals("AVAILABLE", snapshot.at("/2/status").asText());
        assertEquals("TEMPORARILY_UNAVAILABLE", snapshot.at("/3/status").asText());
    }
}
