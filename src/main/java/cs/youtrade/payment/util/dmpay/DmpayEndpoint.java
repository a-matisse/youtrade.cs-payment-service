package cs.youtrade.payment.util.dmpay;

import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import cs.youtrade.payment.config.DmpayCredentials;
import cs.youtrade.payment.util.communication.HttpMethod;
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

    public DmpayEndpoint(@Value("${youtrade.payment.dmpay.base-url}") String baseUrl) {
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

    private <T> T get(DmpayCredentials credentials, String path, Map<String, String> params, Class<T> type) {
        checkLimit();
        try {
            var headers = Map.of("Authorization", "Bearer " + credentials.apiKey());
            return body(client.fetchFromApi(HttpMethod.GET, path, headers, params, TypeToken.get(type)), 200);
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
        client.close();
    }
}
