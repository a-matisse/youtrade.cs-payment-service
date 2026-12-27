package cs.youtrade.payment.util.platega;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import cs.youtrade.payment.api.PaymentMethod;
import cs.youtrade.payment.api.PaymentRate;
import cs.youtrade.payment.api.PaymentRateSource;
import cs.youtrade.payment.config.PlategaCredentials;
import cs.youtrade.payment.util.communication.HttpMethod;
import cs.youtrade.payment.util.communication.ReadFailure;
import cs.youtrade.payment.util.communication.RestAnswer;
import cs.youtrade.payment.util.communication.YtSyncRestClient;
import cs.youtrade.payment.util.finance.ProviderDecimal;
import cs.youtrade.payment.util.gson.JsonFields;
import cs.youtrade.payment.util.platega.dto.PlategaCreatedInvoice;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;

@Component
public class PlategaCommunicationEndpoint {
    private static final String RUB = "RUB";
    private static final String USDT = "USDT";
    private static final int MAX_FIELD_LENGTH = 256;

    private final YtSyncRestClient payments;
    private final YtSyncRestClient rates;
    private final YtSyncRestClient history;

    public PlategaCommunicationEndpoint(@Value("${youtrade.payment.platega.base-url}") String baseUrl,
                                        @Value("${youtrade.payment.platega.rate-base-url}") String rateBaseUrl) {
        payments = YtSyncRestClient.forPaymentsWithoutRedirects(baseUrl);
        history = YtSyncRestClient.forHistory(baseUrl);
        rates = YtSyncRestClient.forPaymentsWithoutRedirects(rateBaseUrl);
    }

    public List<JsonObject> balances(PlategaCredentials credentials) {
        return ReadFailure.require(history.fetchFromApi(HttpMethod.GET, "/balance/all", headers(credentials),
                Map.of(), new TypeToken<List<JsonObject>>() {}));
    }

    public PaymentRate rate(PlategaCredentials credentials, PaymentMethod method) {
        int code = methodCode(method);
        var params = Map.of("merchantId", credentials.merchantId().toString(),
                "paymentMethod", Integer.toString(code), "currencyFrom", RUB, "currencyTo", USDT);
        try {
            var answer = rates.fetchFromApi(HttpMethod.GET, "/rates/payment_method_rate", headers(credentials),
                    params, TypeToken.get(JsonObject.class));
            var body = requireBody(answer, HttpStatus.SERVICE_UNAVAILABLE, "Platega quote unavailable");
            return parseQuote(body, code);
        } catch (JsonParseException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Invalid Platega quote");
        }
    }

    public PlategaCreatedInvoice create(PlategaCredentials credentials, PaymentMethod method, BigDecimal amountRub,
                                        String orderId, String buyerEmail, String buyerId, String payload) {
        Map<String, String> metadata = new HashMap<>();
        metadata.put("user_email", buyerEmail);
        if (buyerId != null) {
            metadata.put("userId", buyerId);
        }
        var request = Map.of("paymentMethod", methodCode(method),
                "paymentDetails", Map.of("amount", amountRub, "currency", RUB),
                "description", "Payment for order " + orderId,
                "return", credentials.returnUrl().toString(), "failedUrl", credentials.failedUrl().toString(),
                "payload", payload, "metadata", metadata);
        try {
            var answer = payments.fetchFromApi(HttpMethod.POST, "/transaction/process",
                    headers(credentials), request, TypeToken.get(JsonObject.class));
            var body = requireBody(answer, HttpStatus.BAD_GATEWAY, "Platega payment creation failed");
            return parseInvoice(body, credentials.merchantId());
        } catch (JsonParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid Platega payment response");
        }
    }

    private static PaymentRate parseQuote(JsonObject body, int expectedMethod) {
        var rate = quoteDecimal(body, "rate");
        var method = quoteDecimal(body, "paymentMethod");
        var updatedAt = JsonFields.instant(JsonFields.text(body, "updatedAt", MAX_FIELD_LENGTH));
        if (!RUB.equals(JsonFields.text(body, "currencyFrom", MAX_FIELD_LENGTH))
                || !USDT.equals(JsonFields.text(body, "currencyTo", MAX_FIELD_LENGTH))
                || method == null || method.compareTo(BigDecimal.valueOf(expectedMethod)) != 0
                || rate == null || rate.signum() <= 0 || updatedAt == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Invalid Platega quote");
        }
        return new PaymentRate(RUB, USDT, rate, PaymentRateSource.PROVIDER, updatedAt.toString());
    }

    private static BigDecimal quoteDecimal(JsonObject body, String field) {
        var value = JsonFields.decimal(body, field, MAX_FIELD_LENGTH);
        if (!ProviderDecimal.supported(value)) {
            return null;
        }
        return value;
    }

    private static PlategaCreatedInvoice parseInvoice(JsonObject body, UUID merchantId) {
        var redirect = checkoutUrl(body);
        var transactionId = parseUuid(JsonFields.text(body, "transactionId", MAX_FIELD_LENGTH));
        if (redirect == null || transactionId == null
                || !merchantId.toString().equalsIgnoreCase(JsonFields.text(body, "merchantId", MAX_FIELD_LENGTH))
                || !"PENDING".equals(JsonFields.text(body, "status", MAX_FIELD_LENGTH))) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid Platega payment response");
        }
        return new PlategaCreatedInvoice(transactionId, redirect);
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.length() != 36) {
            return null;
        }
        try {
            var id = UUID.fromString(value);
            return id.toString().equalsIgnoreCase(value) ? id : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String checkoutUrl(JsonObject body) {
        var element = body.get("redirect");
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            return null;
        }
        try {
            var value = element.getAsString();
            var uri = URI.create(value);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null) {
                return value;
            }
        } catch (IllegalArgumentException ignored) {
            // A malformed provider URL is not safe to return to the buyer.
        }
        return null;
    }

    public static int methodCode(PaymentMethod method) {
        return switch (method) {
            case SBP -> 2;
            case CARD -> 11;
            case CRYPTO -> 13;
        };
    }

    private static Map<String, String> headers(PlategaCredentials credentials) {
        return Map.of("X-MerchantId", credentials.merchantId().toString(),
                "X-Secret", credentials.secret(), "Accept", "application/json");
    }

    private static JsonObject requireBody(RestAnswer<JsonObject> answer, HttpStatus status, String message) {
        if (answer.getStatus() != 200 || answer.getResponse() == null) {
            throw new ResponseStatusException(status, message);
        }
        return answer.getResponse();
    }

    @PreDestroy
    public void close() throws IOException {
        try (payments; rates; history) {
            // Each client owns its pool.
        }
    }
}
