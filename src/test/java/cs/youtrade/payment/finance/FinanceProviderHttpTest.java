package cs.youtrade.payment.finance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import cs.youtrade.payment.config.HeleketCredentials;
import cs.youtrade.payment.config.PaymentProject;
import cs.youtrade.payment.config.PaymentProjectProperties;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.config.TrybitCredentials;
import cs.youtrade.payment.controller.FinanceController;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.finance.provider.FinanceProvider;
import cs.youtrade.payment.finance.provider.HeleketFinanceProvider;
import cs.youtrade.payment.finance.provider.TrybitFinanceProvider;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import cs.youtrade.payment.util.trybit.TrybitCommunicationEndpoint;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

public class FinanceProviderHttpTest {
    private static final int PARALLEL_HISTORY_REQUESTS = 5;
    private static final int HISTORY_CONNECTIONS = 2;
    private static final String PROJECT = "lis-tm";
    private static final LocalDate DAY = LocalDate.of(2024, 2, 29);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HeleketCredentials HELEKET = new HeleketCredentials("history-test-merchant", "local-key");
    private static final TrybitCredentials TRYBIT = new TrybitCredentials("history-test-shop", "local-key", "local-secret");
    private static final PaymentProjects PROJECTS = new PaymentProjects(
            new PaymentProjectProperties(new PaymentProject(HELEKET, TRYBIT, null), null), "");

    @ParameterizedTest
    @EnumSource(value = TopUpType.class, names = {"HELEKET", "TRYBIT"})
    @Timeout(15)
    void saturatedHistoryDoesNotConsumeTheConnectionsForCreatingAndVerifyingPayments(TopUpType type) throws Exception {
        var arrivedOrRejected = new CountDownLatch(PARALLEL_HISTORY_REQUESTS);
        var release = new CountDownLatch(1);
        var enteredHistory = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try (var handlers = Executors.newVirtualThreadPerTaskExecutor();
             var callers = Executors.newVirtualThreadPerTaskExecutor();
             var heleket = new HeleketCommunicationEndpoint(PROJECTS, baseUrl(server), "https://example.test/heleket");
             var trybit = new TrybitCommunicationEndpoint(baseUrl(server))) {
            server.setExecutor(handlers);
            server.createContext("/", exchange -> {
                try (exchange) {
                    exchange.getRequestBody().readAllBytes();
                    String path = exchange.getRequestURI().getPath();
                    if (path.endsWith("/list")) {
                        enteredHistory.incrementAndGet();
                        arrivedOrRejected.countDown();
                        if (awaitRelease(release)) {
                            reply(exchange, completePage(type));
                        }
                    } else {
                        reply(exchange, paymentReply(type, path));
                    }
                }
            });
            server.start();
            try {
                var provider = provider(type, heleket, trybit);
                var requests = new ArrayList<Future<Integer>>();
                for (int i = 0; i < PARALLEL_HISTORY_REQUESTS; i++) {
                    requests.add(callers.submit(() -> callHistory(provider, arrivedOrRejected)));
                }
                assertTrue(arrivedOrRejected.await(5, TimeUnit.SECONDS), "History requests did not apply pressure");
                var payment = callers.submit(() -> {
                    createAndVerifyPayment(type, heleket, trybit);
                    return true;
                });
                assertTrue(payment.get(4, TimeUnit.SECONDS));
                assertEquals(HISTORY_CONNECTIONS, enteredHistory.get());
                release.countDown();
                var outcomes = new ArrayList<Integer>();
                for (var request : requests) {
                    outcomes.add(request.get(3, TimeUnit.SECONDS));
                }
                assertEquals(HISTORY_CONNECTIONS, outcomes.stream().filter(status -> status == 200).count());
                assertEquals(PARALLEL_HISTORY_REQUESTS - HISTORY_CONNECTIONS,
                        outcomes.stream().filter(status -> status == 502).count());
            } finally {
                release.countDown();
                server.stop(0);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = TopUpType.class, names = {"HELEKET", "TRYBIT"})
    @Timeout(15)
    void emptyProviderResponseReturns503AndTheSameCursorCanBeRetried(TopUpType type) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        try (var handlers = Executors.newVirtualThreadPerTaskExecutor();
             var heleket = new HeleketCommunicationEndpoint(PROJECTS, baseUrl(server), "https://example.test/heleket");
             var trybit = new TrybitCommunicationEndpoint(baseUrl(server))) {
            server.setExecutor(handlers);
            server.createContext("/", exchange -> {
                try (exchange) {
                    exchange.getRequestBody().readAllBytes();
                    int call = calls.incrementAndGet();
                    if (call == 1) {
                        reply(exchange, incompletePage(type));
                    } else if (call == 2) {
                        exchange.sendResponseHeaders(204, -1);
                    } else {
                        reply(exchange, completePage(type));
                    }
                }
            });
            server.start();
            try {
                MockMvc mvc = financeMvc(provider(type, heleket, trybit));
                var first = mvc.perform(financeRequest()).andExpect(status().isOk())
                        .andExpect(jsonPath("$.hasMore").value(true)).andReturn().getResponse().getContentAsString();
                String cursor = JSON.readTree(first).path("nextCursor").asText();
                assertFalse(cursor.isBlank());
                mvc.perform(financeRequest().param("cursor", cursor)).andExpect(status().isServiceUnavailable());
                mvc.perform(financeRequest().param("cursor", cursor)).andExpect(status().isOk())
                        .andExpect(jsonPath("$.items[0].invoiceId").value("order"))
                        .andExpect(jsonPath("$.hasMore").value(false));
                assertEquals(3, calls.get());
            } finally {
                server.stop(0);
            }
        }
    }

    private static String baseUrl(HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static FinanceProvider provider(TopUpType type, HeleketCommunicationEndpoint heleket,
                                            TrybitCommunicationEndpoint trybit) {
        return switch (type) {
            case HELEKET -> new HeleketFinanceProvider(heleket, PROJECTS);
            case TRYBIT -> new TrybitFinanceProvider(trybit, PROJECTS);
            default -> throw new IllegalArgumentException("Not a finance provider");
        };
    }

    private static int callHistory(FinanceProvider provider, CountDownLatch rejected) {
        try {
            provider.fetch(PROJECT, DAY, DAY, null, Instant.now());
            return 200;
        } catch (ResponseStatusException e) {
            rejected.countDown();
            return e.getStatusCode().value();
        }
    }

    private static void createAndVerifyPayment(TopUpType type, HeleketCommunicationEndpoint heleket,
                                               TrybitCommunicationEndpoint trybit) {
        if (type == TopUpType.HELEKET) {
            assertEquals(200, heleket.createPayment(PROJECT, "order", BigDecimal.TEN).getStatus());
            assertTrue(heleket.ownsInvoice(HELEKET, "provider-id", "order"));
        } else {
            assertEquals("INV-TEST", trybit.createPayment(TRYBIT, "order", BigDecimal.TEN).uuid());
            assertEquals("order", trybit.getInvoice(TRYBIT, "INV-TEST").orderId());
        }
    }

    private static boolean awaitRelease(CountDownLatch release) {
        try {
            return release.await(12, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void reply(HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static String paymentReply(TopUpType type, String path) {
        if (type == TopUpType.HELEKET) {
            return """
                    {"state":0,"result":{"uuid":"provider-id","order_id":"order"}}
                    """;
        }
        if (path.endsWith("/info")) {
            return """
                    {"status":"success","result":[{"uuid":"INV-TEST","order_id":"order"}]}
                    """;
        }
        return """
                {"status":"success","result":{"uuid":"INV-TEST","order_id":"order"}}
                """;
    }

    private static String incompletePage(TopUpType type) {
        if (type == TopUpType.HELEKET) {
            return """
                    {"state":0,"result":{"items":[],"paginate":{"nextCursor":"second"}}}
                    """;
        }
        return """
                {"status":"success","result":[{"uuid":"INV-PENDING","status":"created"}],"all_count":2}
                """;
    }

    private static String completePage(TopUpType type) {
        if (type == TopUpType.HELEKET) {
            return """
                    {"state":0,"result":{"items":[
                      {"uuid":"provider-id","order_id":"order","status":"paid","created_at":"2024-02-29T00:00:00Z",
                       "merchant_amount":"9.7","payer_currency":"USDT"}
                    ],"paginate":{"nextCursor":null}}}
                    """;
        }
        return """
                {"status":"success","result":[
                  {"uuid":"INV-TEST","order_id":"order","status":"paid","created":"2024-02-29 00:00:00",
                   "received":"0.01","currency":{"code":"LTC"}}
                ],"all_count":2}
                """;
    }

    private static MockMvc financeMvc(FinanceProvider provider) {
        var props = new FinanceProperties(Map.of(PROJECT, "local-token"), "history-cursor-secret-local-use-only");
        var history = new FinanceHistory(List.of(provider), new FinanceCursorCodec(props));
        return MockMvcBuilders.standaloneSetup(new FinanceController(new FinanceAccess(PROJECTS, props), history)).build();
    }

    private static MockHttpServletRequestBuilder financeRequest() {
        return get("/payment/finance/movements").header("Authorization", "Bearer local-token")
                .param("project", PROJECT).param("from", DAY.toString()).param("to", DAY.toString());
    }
}
