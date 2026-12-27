package cs.youtrade.payment.util.dmpay;

import com.google.gson.JsonParseException;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import cs.youtrade.payment.config.DmpayCredentials;
import cs.youtrade.payment.util.communication.HttpMethod;
import cs.youtrade.payment.util.communication.ReadFailure;
import cs.youtrade.payment.util.communication.RestAnswer;
import cs.youtrade.payment.util.communication.YtSyncRestClient;
import cs.youtrade.payment.util.dmpay.dto.DmpayInvoice;
import cs.youtrade.payment.util.dmpay.dto.DmpayPage;
import cs.youtrade.payment.util.dmpay.dto.DmpayTerms;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Component
public class DmpayEndpoint {
    private volatile Instant retryAt = Instant.MIN;
    private final YtSyncRestClient client;
    private final YtSyncRestClient history;
    private long minute;
    private int requests;

    public DmpayEndpoint(@Value("${youtrade.payment.dmpay.base-url}") String baseUrl) {
        history = YtSyncRestClient.forHistory(baseUrl);
        client = YtSyncRestClient.forPaymentsWithoutRedirects(baseUrl);
    }

    public DmpayTerms terms(DmpayCredentials credentials) {
        return get(credentials, "/payments/terms", Map.of(), DmpayTerms.class);
    }

    public DmpayInvoice create(DmpayCredentials credentials, String order, BigDecimal rub) {
        checkLimit();
        var request = new LinkedHashMap<String, String>();
        request.put("amount_rub", rub.toPlainString());
        request.put("order_id", order);
        var headers = Map.of("Authorization", "Bearer " + credentials.apiKey(), "Idempotency-Key", order);
        try {
            var response = client.fetchFromApi(HttpMethod.POST, "/payments", headers, Map.of(),
                    request, TypeToken.get(DmpayInvoice.class));
            if (response.getStatus() == 409) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "DMpay order conflict");
            }
            if (response.getStatus() == 422) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "DMpay rejected payment parameters");
            }
            return body(response, 201);
        } catch (JsonParseException ex) {
            throw invalidResponse();
        }
    }

    public DmpayInvoice lookup(DmpayCredentials credentials, String order) {
        var page = get(credentials, "/payments", Map.of("order_id", order), DmpayPage.class);
        if (page.total() != 1 || page.items() == null || page.items().size() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "DMpay order not uniquely identified");
        }
        var invoice = page.items().getFirst();
        if (invoice == null || !order.equals(invoice.orderId())) {
            throw invalidResponse();
        }
        return invoice;
    }

    public DmpayInvoice status(DmpayCredentials credentials, UUID id) {
        return get(credentials, "/payments/" + id, Map.of(), DmpayInvoice.class);
    }

    public JsonObject owner(String readKey) {
        return get(history, readKey, "/me", Map.of(), JsonObject.class);
    }

    public JsonObject balance(String readKey) {
        return get(history, readKey, "/payments/balance", Map.of(), JsonObject.class);
    }

    public JsonObject page(String readKey, boolean payments, int offset, int limit) {
        String path = payments ? "/payments" : "/transactions";
        return get(history, readKey, path, Map.of("offset", String.valueOf(offset), "limit", String.valueOf(limit)),
                JsonObject.class);
    }

    private synchronized void reserveRead() {
        long now = Instant.now().getEpochSecond();
        if (minute != now / 60) {
            minute = now / 60;
            requests = 0;
        }
        // Keep reconciliation below the dedicated key quota on a single instance.
        if (++requests > 4) throw new ReadFailure(429, 60 - now % 60);
    }

    private <T> T get(DmpayCredentials credentials, String path, Map<String, String> params, Class<T> type) {
        return get(client, credentials.apiKey(), path, params, type);
    }

    private <T> T get(YtSyncRestClient transport, String key, String path,
                      Map<String, String> params, Class<T> type) {
        if (transport == history) reserveRead();
        else checkLimit();
        try {
            var headers = Map.of("Authorization", "Bearer " + key);
            var answer = transport.fetchFromApi(HttpMethod.GET, path, headers, params, TypeToken.get(type));
            if (transport == history) return ReadFailure.require(answer);
            return body(answer, 200);
        } catch (JsonParseException ex) {
            throw invalidResponse();
        }
    }

    private void checkLimit() {
        if (Instant.now().isBefore(retryAt)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "DMpay rate limit");
        }
    }

    private <T> T body(RestAnswer<T> answer, int expected) {
        if (answer.getStatus() == 429) {
            String header = answer.getRetryAfter();
            long delay = header != null && header.matches("[0-9]{1,6}") ? Long.parseLong(header) : 60;
            retryAt = Instant.now().plusSeconds(delay);
        }
        if (answer.getStatus() == 429 || answer.getStatus() == 503) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "DMpay temporarily unavailable");
        }
        if (answer.getStatus() != expected || answer.getResponse() == null) {
            throw invalidResponse();
        }
        return answer.getResponse();
    }

    private static ResponseStatusException invalidResponse() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid DMpay response");
    }

    @PreDestroy
    public void close() throws IOException {
        try (client; history) {
            // Each client owns its pool.
        }
    }
}
