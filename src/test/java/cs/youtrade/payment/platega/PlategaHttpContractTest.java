package cs.youtrade.payment.platega;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import cs.youtrade.payment.api.PaymentRate;
import cs.youtrade.payment.api.PaymentRateSource;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.api.event.UserPaymentProcedureDto;
import cs.youtrade.payment.config.PaymentProject;
import cs.youtrade.payment.config.PaymentProjectProperties;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.config.PlategaCredentials;
import cs.youtrade.payment.controller.InnerPaymentController;
import cs.youtrade.payment.controller.PaymentRatesController;
import cs.youtrade.payment.controller.dto.UserPaymentCreateDto;
import cs.youtrade.payment.controller.platega.PlategaController;
import cs.youtrade.payment.controller.platega.dto.PlategaNotification;
import cs.youtrade.payment.service.platega.PlategaEventPublisher;
import cs.youtrade.payment.service.platega.PlategaPaymentService;
import cs.youtrade.payment.service.platega.PlategaRates;
import cs.youtrade.payment.service.trybit.TrybitPaymentService;
import cs.youtrade.payment.util.gson.PaymentEventJson;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import cs.youtrade.payment.util.platega.PlategaCommunicationEndpoint;
import cs.youtrade.payment.util.platega.PlategaWebhookAuthenticator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

public class PlategaHttpContractTest {
    private static final String PROJECT = "lis-tm";
    private static final String OTHER_PROJECT = "twister-pay";
    private static final UUID MERCHANT = UUID.fromString("42b9bbf8-7fce-42d0-a334-9cdec5e3dda9");
    private static final UUID OTHER_MERCHANT = UUID.fromString("80848137-8df4-498c-9ac9-5092a6121dbd");
    private static final UUID TRANSACTION = UUID.fromString("ec067337-3cae-4f9b-8268-f9f09d3103de");
    private static final String SECRET = "fixture-platega-key";
    private static final String OTHER_SECRET = "fixture-other-platega-key";
    private static final ObjectMapper JSON = new ObjectMapper();

    private HttpServer server;
    private PlategaCommunicationEndpoint endpoint;
    private MockMvc mvc;
    private PlategaEventPublisher publisher;
    private HeleketCommunicationEndpoint heleket;
    private TrybitPaymentService trybit;
    private final AtomicInteger quotes = new AtomicInteger();
    private final AtomicInteger creations = new AtomicInteger();
    private final AtomicReference<String> rateQuery = new AtomicReference<>();
    private final AtomicReference<String> rateHeaders = new AtomicReference<>();
    private final AtomicReference<JsonNode> createBody = new AtomicReference<>();
    private volatile int rateStatus = 200;
    private volatile int createStatus = 200;
    private volatile String rate = "0.0105";
    private volatile String rateCurrencyTo = "USDT";
    private volatile String createRedirect = "https://checkout.example/form";

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/rates/payment_method_rate", this::rateResponse);
        server.createContext("/transaction/process", this::createResponse);
        server.start();
        String address = "http://127.0.0.1:" + server.getAddress().getPort();
        endpoint = new PlategaCommunicationEndpoint(address, address);
        var projects = new PaymentProjects(new PaymentProjectProperties(
                project(MERCHANT, SECRET), project(OTHER_MERCHANT, OTHER_SECRET)), "");
        var rates = new PlategaRates(projects, endpoint);
        publisher = mock(PlategaEventPublisher.class);
        heleket = mock(HeleketCommunicationEndpoint.class);
        trybit = mock(TrybitPaymentService.class);
        mvc = MockMvcBuilders.standaloneSetup(new PaymentRatesController(projects, rates, null),
                new PlategaController(new PlategaPaymentService(projects, rates, endpoint, publisher),
                        new PlategaWebhookAuthenticator(projects)),
                new InnerPaymentController(heleket, trybit, projects)).build();
    }

    @AfterEach
    void tearDown() throws IOException {
        server.stop(0);
        endpoint.close();
    }

    @Test
    void sbpRatesContainDerivedUsdAndIdentityWithoutMultipleProviderCalls() throws Exception {
        mvc.perform(rates(PROJECT, "PLATEGA", "SBP"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].fromCurrency").value("RUB"))
                .andExpect(jsonPath("$[0].toCurrency").value("USDT"))
                .andExpect(jsonPath("$[0].source").value("PROVIDER"))
                .andExpect(jsonPath("$[1].fromCurrency").value("RUB"))
                .andExpect(jsonPath("$[1].toCurrency").value("USD"))
                .andExpect(jsonPath("$[1].rate").value(0.0105))
                .andExpect(jsonPath("$[1].source").value("ACCOUNTING_PARITY"))
                .andExpect(jsonPath("$[1].updatedAt").value("2026-12-11T08:00:00Z"))
                .andExpect(jsonPath("$[2].fromCurrency").value("USDT"))
                .andExpect(jsonPath("$[2].toCurrency").value("USD"))
                .andExpect(jsonPath("$[2].rate").value(1))
                .andExpect(jsonPath("$[?(@.source == 'IDENTITY')].fromCurrency", contains("RUB", "USD", "USDT")))
                .andExpect(jsonPath("$[?(@.source == 'IDENTITY')].toCurrency", contains("RUB", "USD", "USDT")))
                .andExpect(jsonPath("$[?(@.source == 'IDENTITY')].rate", contains(1, 1, 1)));
        assertEquals(1, quotes.get());
        assertTrue(rateQuery.get().contains("paymentMethod=2"));
        assertTrue(rateQuery.get().contains("currencyFrom=RUB"));
        assertTrue(rateQuery.get().contains("currencyTo=USDT"));
        assertEquals(0, creations.get());
    }

    @Test
    void unsupportedProviderAndLegacyMethodFailBeforeNetwork() throws Exception {
        for (var provider : new String[]{"HELEKET", "TRYBIT"}) {
            mvc.perform(rates(PROJECT, provider, "CRYPTO"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Получение курсов для этого провайдера не поддерживается"));
            mvc.perform(post("/payment/create/" + provider.toLowerCase(Locale.ROOT))
                    .param("project", PROJECT).param("id", "order").param("amount", "10").param("method", "CARD"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(rates(PROJECT, "PLATEGA", "")).andExpect(status().isBadRequest());
        mvc.perform(rates("unknown", "PLATEGA", "CARD")).andExpect(status().isBadRequest());
        verifyNoInteractions(heleket, trybit);
        assertEquals(0, quotes.get());
    }

    @ParameterizedTest
    @CsvSource({"SBP,2", "CARD,11", "CRYPTO,13", "DEFAULT,2"})
    void createUsesSelectedMethodAndOnlyProjectMerchant(String method, int code) throws Exception {
        var request = createRequest(OTHER_PROJECT);
        if (!"DEFAULT".equals(method)) {
            request.param("method", method);
        }
        mvc.perform(request).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("order-1"))
                .andExpect(jsonPath("$.type").value("PLATEGA"))
                .andExpect(jsonPath("$.amount").value(10.50))
                .andExpect(jsonPath("$.amountRub").value(1000))
                .andExpect(jsonPath("$.url").value("https://checkout.example/form"))
                .andExpect(jsonPath("$.quote.rate").value(0.0105));
        assertEquals(1, quotes.get());
        assertEquals(1, creations.get());
        assertTrue(rateQuery.get().contains("paymentMethod=" + code));
        assertTrue(rateQuery.get().contains("merchantId=" + OTHER_MERCHANT));
        assertEquals(OTHER_MERCHANT + ":" + OTHER_SECRET, rateHeaders.get());
        var body = createBody.get();
        assertEquals(code, body.path("paymentMethod").asInt());
        assertEquals("RUB", body.at("/paymentDetails/currency").asText());
        assertEquals(1000, body.at("/paymentDetails/amount").asInt());
        assertEquals("12345@telegram.org", body.at("/metadata/user_email").asText());
        assertEquals("12345", body.at("/metadata/userId").asText());
        assertEquals("Payment for order order-1", body.path("description").asText());
        assertEquals("https://merchant.example/success", body.path("return").asText());
        assertEquals("https://merchant.example/fail", body.path("failedUrl").asText());
        assertFalse(body.has("id"));
        assertFalse(body.path("payload").asText().contains("@telegram.org"));
        assertFalse(body.path("payload").asText().contains(OTHER_SECRET));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fixture+test@bücher.example", "fixture@col·legi.cat", "fixture@col·legi。cat",
            "fixture@xn--bcher-kva.example", "fixture@XN--collegi-xma.cat",
            "fixture@straße.de", "fixture@xn--strae-oqa.de",
            "fixture@نامه\u200Cای.ir", "fixture@क्\u200Dष.example"})
    void acceptsInternationalizedDomainAndPassesAddressThrough(String email) throws Exception {
        mvc.perform(createRequest(PROJECT, "1000", email)).andExpect(status().isOk());
        assertEquals(email, createBody.get().at("/metadata/user_email").asText());
        assertEquals(1, quotes.get());
        assertEquals(1, creations.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"fixture@merchant..example", "fixture@-merchant.example",
            "fixture@merchant.example.", "fixture..tag@merchant.example",
            "fixture@merchant.example\u200B", "fixture@mer\u00ADchant.example", "fixture@merchant.exa\u034Fmple",
            "fixture@merchant\u180F.example", "fixture@merchant\uDB40\uDD00.example", "fixture@merchant\u1806.example",
            "fixture@col·egi.cat", "fixture@xn--colegi-dla.cat", "fixture@xn--a.example",
            "fixture@\u1820\u1806\u1821.example", "fixture@xn--c6e5ce.example"})
    void invalidEmailFailsBeforeQuoteOrInvoiceRequest(String email) throws Exception {
        mvc.perform(createRequest(PROJECT, "1000", email)).andExpect(status().isBadRequest());
        assertEquals(0, quotes.get());
        assertEquals(0, creations.get());
        verifyNoInteractions(publisher);
    }

    @Test
    void unavailableOrInvalidQuoteDoesNotCreateAnInvoice() throws Exception {
        rateStatus = 503;
        mvc.perform(rates(PROJECT, "PLATEGA", "SBP")).andExpect(status().isServiceUnavailable());
        mvc.perform(createRequest(PROJECT)).andExpect(status().isServiceUnavailable());
        rateStatus = 200;
        rate = "0";
        mvc.perform(createRequest(PROJECT)).andExpect(status().isServiceUnavailable());
        rate = "0.0105";
        rateCurrencyTo = "USD";
        mvc.perform(createRequest(PROJECT)).andExpect(status().isServiceUnavailable());
        assertEquals(0, creations.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e-31", "1e32", "12345678901234567890123456789012.12345678901234567"})
    void outOfBoundsQuoteCannotBeUsedForRatesOrInvoices(String providerRate) throws Exception {
        rate = providerRate;
        mvc.perform(rates(PROJECT, "PLATEGA", "SBP")).andExpect(status().isServiceUnavailable());
        mvc.perform(createRequest(PROJECT)).andExpect(status().isServiceUnavailable());
        assertEquals(0, creations.get());
        verifyNoInteractions(publisher);
    }

    @Test
    void acceptsQuoteWithDecimalEncodedAsAString() throws Exception {
        rate = "\"0.0105\"";
        mvc.perform(rates(PROJECT, "PLATEGA", "SBP")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].rate").value(0.0105));
    }

    @Test
    void unsuccessfulCreationIsNotRetried() throws Exception {
        createStatus = 503;
        mvc.perform(createRequest(PROJECT)).andExpect(status().isBadGateway());
        assertEquals(1, creations.get());
    }

    @Test
    void invalidProviderCheckoutResponseIsNotRegistered() throws Exception {
        createRedirect = "http://checkout.example/form";
        mvc.perform(createRequest(PROJECT)).andExpect(status().isBadGateway());
        assertEquals(1, creations.get());
        verifyNoInteractions(publisher);
    }

    @Test
    void credentialsWithoutReturnUrlsCanReadRatesButNotIssueAnInvoice() throws Exception {
        var credentials = new PlategaCredentials(MERCHANT, SECRET, null, null);
        var projects = new PaymentProjects(new PaymentProjectProperties(new PaymentProject(null, null, credentials), null), "");
        var rates = new PlategaRates(projects, endpoint);
        var readOnly = MockMvcBuilders.standaloneSetup(new PaymentRatesController(projects, rates, null),
                new PlategaController(new PlategaPaymentService(projects, rates, endpoint, publisher),
                        new PlategaWebhookAuthenticator(projects)),
                new InnerPaymentController(heleket, trybit, projects)).build();
        readOnly.perform(get("/payment/methods").param("project", PROJECT))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        readOnly.perform(createRequest(PROJECT)).andExpect(status().isServiceUnavailable());
        assertEquals(0, quotes.get());
        assertEquals(0, creations.get());
        readOnly.perform(rates(PROJECT, "PLATEGA", "SBP")).andExpect(status().isOk());
        assertEquals(1, quotes.get());
    }

    @Test
    void roundsLockedProductOnlyAtTheAccountingBoundary() throws Exception {
        rate = "\"0.01000000000000000003\"";
        var response = mvc.perform(createRequest(PROJECT, "1.50")).andExpect(status().isOk())
                .andReturn().getResponse();
        var expected = new BigDecimal("0.01500000000000000004");
        var actual = JSON.reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .readTree(response.getContentAsString());
        assertEquals(0, expected.compareTo(actual.path("amount").decimalValue()));
        var payload = createBody.get().path("payload").asText();
        mvc.perform(callback(PROJECT, MERCHANT, SECRET, payload, "CONFIRMED", "RUB", new BigDecimal("1.50"), 2))
                .andExpect(status().isOk());
        var event = ArgumentCaptor.forClass(UserPaymentProcedureDto.class);
        verify(publisher).publish(eq(TRANSACTION), eq(payload), event.capture());
        assertEquals(0, expected.compareTo(event.getValue().getAmount()));
        assertEquals(expected.toPlainString(), event.getValue().getFinance().customerAmount().amountUsd());
    }

    @Test
    void rejectsAccountingOverflowBeforeCreatingExternalInvoice() throws Exception {
        rate = "100000000000000000";
        mvc.perform(createRequest(PROJECT)).andExpect(status().isServiceUnavailable());
        assertEquals(0, creations.get());
    }

    @Test
    void legacyPayloadRetainsUnroundedValuation() throws Exception {
        mvc.perform(createRequest(PROJECT)).andExpect(status().isOk());
        var payload = createBody.get().path("payload").asText()
                .replace(",\"calculation\":\"V2\"", "")
                .replace("0.0105", "0.010500000000000000000001");
        mvc.perform(callback(PROJECT, MERCHANT, SECRET, payload, "CONFIRMED", "RUB", 1000, 2))
                .andExpect(status().isOk());
        var event = ArgumentCaptor.forClass(UserPaymentProcedureDto.class);
        verify(publisher).publish(eq(TRANSACTION), eq(payload), event.capture());
        assertEquals(0, new BigDecimal("10.500000000000000000001").compareTo(event.getValue().getAmount()));
    }

    @Test
    void callbackUsesLockedQuoteAndPublishesOnlyObservedPaymentFacts() throws Exception {
        mvc.perform(createRequest(PROJECT)).andExpect(status().isOk());
        var payload = createBody.get().path("payload").asText();
        verify(publisher).register(PROJECT, TRANSACTION, payload);
        rate = "0.0999";
        mvc.perform(rates(PROJECT, "PLATEGA", "SBP"))
                .andExpect(jsonPath("$[1].rate").value(0.0999));
        mvc.perform(callback(PROJECT, MERCHANT, SECRET, payload, "CONFIRMED", "RUB", 1000, 2))
                .andExpect(status().isOk());

        ArgumentCaptor<UserPaymentProcedureDto> event = ArgumentCaptor.forClass(UserPaymentProcedureDto.class);
        verify(publisher).publish(eq(TRANSACTION), eq(payload), event.capture());
        var stored = JSON.readTree(PaymentEventJson.serialize(event.getValue()));
        assertEquals("COMPLETED", stored.path("status").asText());
        assertEquals("order-1", stored.path("id").asText());
        assertEquals(PROJECT, stored.path("project").asText());
        assertEquals(10.50, stored.path("amount").asDouble());
        assertEquals(stored.path("paidAt"), stored.at("/finance/observedAt"));
        assertFalse(stored.path("paidAt").asText().isBlank());
        assertEquals("1000", stored.at("/finance/customerAmount/amount").asText());
        assertEquals("10.5", stored.at("/finance/customerAmount/amountUsd").asText());
        assertEquals("PLATEGA.RUB_USDT_PARITY", stored.at("/finance/customerAmount/valuationSource").asText());
        assertFalse(stored.has("receivedAmountUsd"));
        assertTrue(stored.at("/finance/fees").isNull());
        assertFalse(stored.path("finance").has("merchantAmount"));
        assertEquals(2, quotes.get());
        assertEquals(1, creations.get());
    }

    @Test
    void missingCallbackHeadersReturnUnauthorizedWithoutProcessingTheInvoice() throws Exception {
        mvc.perform(callback(PROJECT, null, SECRET, null, "CONFIRMED", "RUB", 1000, 2))
                .andExpect(status().isUnauthorized());
        mvc.perform(callback(PROJECT, MERCHANT, null, null, "CONFIRMED", "RUB", 1000, 2))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(publisher);
    }

    @Test
    void callbackIsScopedToMerchantProjectAndOriginalInvoice() throws Exception {
        mvc.perform(createRequest(PROJECT)).andExpect(status().isOk());
        var payload = createBody.get().path("payload").asText();
        mvc.perform(callback(PROJECT, OTHER_MERCHANT, OTHER_SECRET, payload, "CONFIRMED", "RUB", 1000, 2))
                .andExpect(status().isUnauthorized());
        mvc.perform(callback(PROJECT, MERCHANT, "invalid", payload, "CONFIRMED", "RUB", 1000, 2))
                .andExpect(status().isUnauthorized());
        mvc.perform(callback(OTHER_PROJECT, OTHER_MERCHANT, OTHER_SECRET, payload, "CONFIRMED", "RUB", 1000, 2))
                .andExpect(status().isBadRequest());
        mvc.perform(callback(PROJECT, MERCHANT, SECRET, payload, "CONFIRMED", "USDT", 1000, 2))
                .andExpect(status().isBadRequest());
        mvc.perform(callback(PROJECT, MERCHANT, SECRET, payload, "CONFIRMED", "RUB", 999, 2))
                .andExpect(status().isBadRequest());
        mvc.perform(callback(PROJECT, MERCHANT, SECRET, payload, "CONFIRMED", "RUB", 1000, 11))
                .andExpect(status().isBadRequest());
        mvc.perform(callback(PROJECT, MERCHANT, SECRET, payload, "CONFIRMED", "RUB", 1000, 2.5))
                .andExpect(status().isBadRequest());
        mvc.perform(callback(PROJECT, MERCHANT, SECRET, payload, "CHARGEBACKED", "RUB", 1000, 2))
                .andExpect(status().isOk());
        verify(publisher).register(PROJECT, TRANSACTION, payload);
        verifyNoMoreInteractions(publisher);
    }

    @ParameterizedTest
    @CsvSource({"CONFIRMED,", "CANCELED,other shop order"})
    void issuedUuidWithMissingOrForeignPayloadIsRejected(String providerStatus, String payload) throws Exception {
        mvc.perform(createRequest(PROJECT)).andExpect(status().isOk());
        doThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST))
                .when(publisher).rejectUnexpectedPayloadForIssuedInvoice(PROJECT, TRANSACTION);

        mvc.perform(callback(PROJECT, MERCHANT, SECRET, payload, providerStatus, "RUB", 1000, 2))
                .andExpect(status().isBadRequest());
        verify(publisher).register(PROJECT, TRANSACTION, createBody.get().path("payload").asText());
        verify(publisher).rejectUnexpectedPayloadForIssuedInvoice(PROJECT, TRANSACTION);
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void unknownInvoiceWithoutServicePayloadIsAcknowledged() throws Exception {
        mvc.perform(callback(PROJECT, MERCHANT, SECRET, "other shop order", "CONFIRMED", "RUB", 1000, 2))
                .andExpect(status().isOk());
        verify(publisher).rejectUnexpectedPayloadForIssuedInvoice(PROJECT, TRANSACTION);
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void normalizesTrailingZerosBeforeEncodingTheIssuedPayload() throws Exception {
        mvc.perform(createRequest(PROJECT, "1000." + "0".repeat(4100))).andExpect(status().isOk());
        var sent = createBody.get();
        assertEquals("1000", sent.at("/paymentDetails/amount").asText());
        var payload = sent.path("payload").asText();
        assertTrue(payload.length() < 4096);
        verify(publisher).register(PROJECT, TRANSACTION, payload);
        mvc.perform(callback(PROJECT, MERCHANT, SECRET, payload, "CONFIRMED", "RUB", 1000, 2))
                .andExpect(status().isOk());
        verify(publisher).publish(eq(TRANSACTION), eq(payload), any(UserPaymentProcedureDto.class));
    }

    @Test
    void returnsNoCheckoutLinkWhenTheIssuedInvoiceCannotBeRegistered() throws Exception {
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE))
                .when(publisher).register(eq(PROJECT), eq(TRANSACTION), anyString());
        mvc.perform(createRequest(PROJECT)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.url").doesNotExist());
        assertEquals(1, creations.get());
    }

    @Test
    void notificationDiagnosticStringContainsOnlyTheTransactionId() {
        var notification = new PlategaNotification(TRANSACTION, new BigDecimal("1234.56"),
                "RUB", "CONFIRMED", BigDecimal.valueOf(2), "private-order-context", null, null, null);
        assertEquals("PlategaNotification[id=" + TRANSACTION + "]", notification.toString());
    }

    @Test
    void checkoutDiagnosticStringContainsOnlyOrderIdAndProvider() {
        var quote = new PaymentRate("RUB", "USDT", new BigDecimal("0.0105"), PaymentRateSource.PROVIDER,
                "2026-12-11T08:00:00Z");
        var dto = UserPaymentCreateDto.builder().id("order-1").type(TopUpType.PLATEGA)
                .amount(new BigDecimal("10.50")).amountRub(BigDecimal.valueOf(1000))
                .quote(quote).url("https://checkout.example/form").build();
        assertEquals("UserPaymentCreateDto(id=order-1, type=PLATEGA)", dto.toString());
    }

    private static PaymentProject project(UUID merchant, String secret) {
        return new PaymentProject(null, null, new PlategaCredentials(merchant, secret,
                URI.create("https://merchant.example/success"), URI.create("https://merchant.example/fail")));
    }

    private static MockHttpServletRequestBuilder rates(String project, String provider, String method) {
        return get("/payment/rates").param("project", project).param("provider", provider).param("method", method);
    }

    private static MockHttpServletRequestBuilder createRequest(String project) throws IOException {
        return createRequest(project, "1000");
    }

    private static MockHttpServletRequestBuilder createRequest(String project, String amount) throws IOException {
        return createRequest(project, amount, "12345@telegram.org");
    }

    private static MockHttpServletRequestBuilder createRequest(String project, String amount, String email) throws IOException {
        return post("/payment/create/platega").param("project", project).param("id", "order-1")
                .param("amountRub", amount).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("buyerEmail", email, "buyerId", "12345")));
    }

    private static MockHttpServletRequestBuilder callback(String project, UUID merchant, String secret,
                                                          String payload, String status, String currency,
                                                          Number amount, Number method) throws IOException {
        var body = JSON.createObjectNode().put("id", TRANSACTION.toString()).put("status", status)
                .put("currency", currency);
        body.set("amount", JSON.valueToTree(amount));
        body.set("paymentMethod", JSON.valueToTree(method));
        if (payload != null) {
            body.put("payload", payload);
        }
        var request = post("/webhook/platega/{project}", project).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body));
        if (merchant != null) {
            request.header("X-MerchantId", merchant.toString());
        }
        if (secret != null) {
            request.header("X-Secret", secret);
        }
        return request;
    }

    private void rateResponse(HttpExchange exchange) throws IOException {
        quotes.incrementAndGet();
        String query = exchange.getRequestURI().getRawQuery();
        rateQuery.set(query);
        rateHeaders.set(exchange.getRequestHeaders().getFirst("X-MerchantId") + ":"
                + exchange.getRequestHeaders().getFirst("X-Secret"));
        var method = Arrays.stream(query.split("&")).filter(x -> x.startsWith("paymentMethod="))
                .findFirst().orElseThrow().substring("paymentMethod=".length());
        respond(exchange, rateStatus, """
                {"paymentMethod":%s,"currencyFrom":"RUB","currencyTo":"%s","rate":%s,"updatedAt":"2026-12-11T08:00:00Z"}
                """.formatted(method, rateCurrencyTo, rate));
    }

    private void createResponse(HttpExchange exchange) throws IOException {
        creations.incrementAndGet();
        createBody.set(JSON.readTree(exchange.getRequestBody()));
        respond(exchange, createStatus, """
                {"transactionId":"%s","merchantId":"%s","redirect":"%s","status":"PENDING"}
                """.formatted(TRANSACTION, exchange.getRequestHeaders().getFirst("X-MerchantId"), createRedirect));
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        try (exchange) {
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
