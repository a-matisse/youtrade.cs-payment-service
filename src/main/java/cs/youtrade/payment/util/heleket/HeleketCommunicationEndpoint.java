package cs.youtrade.payment.util.heleket;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import cs.youtrade.payment.config.HeleketCredentials;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.util.heleket.dto.HeleketPaymentCreateAnsDto;
import cs.youtrade.payment.util.communication.HttpMethod;
import cs.youtrade.payment.util.communication.ReadFailure;
import cs.youtrade.payment.util.communication.ReadOnlyPostRetryStrategy;
import cs.youtrade.payment.util.communication.RestAnswer;
import cs.youtrade.payment.util.communication.YtSyncRestClient;
import cs.youtrade.payment.util.gson.GsonConfig;
import cs.youtrade.payment.util.heleket.dto.HeleketPaymentCreateDto;
import cs.youtrade.payment.util.heleket.dto.HeleketHistoryResponse;
import jakarta.annotation.PreDestroy;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static cs.youtrade.payment.util.heleket.HeleketSignatureProcessor.escapeForwardSlashes;
import static cs.youtrade.payment.util.heleket.HeleketSignatureProcessor.generateSignature;

@Component
public class HeleketCommunicationEndpoint implements AutoCloseable {
    private static final Gson GSON = GsonConfig.createGson();
    private static final String INVOICE_LOOKUP = "/payment/info";
    private final PaymentProjects projects;
    private final String callbackUrl;
    private final YtSyncRestClient paymentClient;
    private final YtSyncRestClient historyClient;

    public HeleketCommunicationEndpoint(
            PaymentProjects projects,
            @Value("${youtrade.payment.heleket.base-url}") String baseUrl,
            @Value("${youtrade.payment.heleket.callback-base-url}") String callbackUrl
    ) {
        this.projects = projects;
        this.callbackUrl = callbackUrl.endsWith("/") ? callbackUrl.substring(0, callbackUrl.length() - 1) : callbackUrl;
        this.paymentClient = YtSyncRestClient.forPayments(baseUrl, new ReadOnlyPostRetryStrategy(INVOICE_LOOKUP));
        this.historyClient = YtSyncRestClient.forHistory(baseUrl);
    }

    public RestAnswer<HeleketPaymentCreateAnsDto> createPayment(
            String project,
            String id,
            BigDecimal amount
    ) {
        var credentials = projects.heleket(project);
        var dto = HeleketPaymentCreateDto
                .builder()
                .amount(amount.toPlainString())
                .order_id(id)
                .currency("USD")
                .url_callback(callbackUrl + "/" + project)
                .build();

        return postSigned("/payment", credentials, dto);
    }

    public boolean ownsInvoice(HeleketCredentials credentials, String uuid, String orderId) {
        var answer = postSigned(INVOICE_LOOKUP, credentials, Map.of("uuid", uuid));
        if (answer.getStatus() == 404 || answer.getStatus() == 422) {
            return false;
        }
        var response = answer.getResponse();
        if (answer.getStatus() < 200 || answer.getStatus() >= 300 || response == null || response.getState() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not verify Heleket invoice ownership");
        }
        var invoice = response.getResult();
        return response.getState() == 0 && invoice != null
                && uuid.equals(invoice.getUuid()) && orderId.equals(invoice.getOrderId());
    }

    private RestAnswer<HeleketPaymentCreateAnsDto> postSigned(String path, HeleketCredentials credentials, Object body) {
        return postSigned(paymentClient, path, credentials, body, Map.of(), new TypeToken<>() {});
    }

    public JsonObject listInvoicePage(HeleketCredentials credentials, LocalDate from, LocalDate to, String cursor) {
        return list(credentials, "/payment/list", from, to, cursor, " 00:00:00");
    }

    public JsonObject listPayoutPage(HeleketCredentials credentials, LocalDate from, LocalDate to, String cursor) {
        return list(credentials, "/payout/list", from, to, cursor, " 03:00:00");
    }

    public JsonArray balances(HeleketCredentials credentials) {
        var body = ReadFailure.require(postSigned(historyClient, "/balance", credentials, Map.of(), Map.of(),
                TypeToken.get(JsonObject.class)));
        if (body.get("state").getAsInt() != 0) throw new IllegalArgumentException("Invalid Heleket balance");
        return body.getAsJsonArray("result");
    }

    private JsonObject list(HeleketCredentials credentials, String path, LocalDate from, LocalDate to,
                            String cursor, String midnight) {
        var query = Map.<String, String>of();
        if (cursor != null) {
            query = Map.of("cursor", cursor);
        }
        var body = Map.of("date_from", from + midnight, "date_to", to.plusDays(1) + midnight);
        var answer = postSigned(historyClient, path, credentials, body, query,
                new TypeToken<HeleketHistoryResponse>() {});
        var response = ReadFailure.require(answer);
        if (response.state() == null || response.state() != 0 || response.result() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Heleket history request failed");
        }
        var result = response.result();
        if (result.has("merchant_uuid") && !credentials.merchantId().equalsIgnoreCase(result.get("merchant_uuid").getAsString())) {
            throw new ReadFailure(403, 60);
        }
        return result;
    }

    private <T> RestAnswer<T> postSigned(
            YtSyncRestClient client, String path, HeleketCredentials credentials, Object body, Map<String, String> query,
            TypeToken<T> type
    ) {
        String json = escapeForwardSlashes(GSON.toJson(body));
        var headers = Map.of(
                "merchant", credentials.merchantId(),
                "sign", generateSignature(json, credentials.apiKey())
        );
        return client.fetchFromApi(HttpMethod.POST, path, headers, query,
                new StringEntity(json, ContentType.APPLICATION_JSON), type);
    }

    @PreDestroy
    @Override
    public void close() throws IOException {
        try (paymentClient; historyClient) {
            // Each client owns its pool.
        }
    }
}
