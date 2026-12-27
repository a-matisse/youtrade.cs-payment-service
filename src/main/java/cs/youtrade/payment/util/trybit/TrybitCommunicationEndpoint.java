package cs.youtrade.payment.util.trybit;

import com.google.gson.JsonParseException;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import cs.youtrade.payment.config.TrybitCredentials;
import cs.youtrade.payment.util.communication.HttpMethod;
import cs.youtrade.payment.util.communication.ReadFailure;
import cs.youtrade.payment.util.communication.RestAnswer;
import cs.youtrade.payment.util.communication.YtSyncRestClient;
import cs.youtrade.payment.util.trybit.dto.TrybitApiResponse;
import cs.youtrade.payment.util.trybit.dto.TrybitInvoice;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@Component
public class TrybitCommunicationEndpoint implements AutoCloseable {
    private static final DateTimeFormatter LIST_DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu");
    private static final String LIST_PATH = "/invoice/merchant/list";
    private final YtSyncRestClient paymentClient;
    private final YtSyncRestClient historyClient;

    public TrybitCommunicationEndpoint(
            @Value("${youtrade.payment.trybit.base-url}") String baseUrl
    ) {
        this.paymentClient = YtSyncRestClient.forPayments(baseUrl);
        this.historyClient = YtSyncRestClient.forHistory(baseUrl);
    }

    public TrybitInvoice createPayment(TrybitCredentials credentials, String id, BigDecimal amount) {
        return request(credentials, "/invoice/create", Map.of(
                "shop_id", credentials.shopId(), "amount", amount, "currency", "USD", "order_id", id,
                "add_fields", Map.of("time_to_pay", Map.of("hours", 1, "minutes", 0))
        ), new TypeToken<TrybitApiResponse<TrybitInvoice>>() {});
    }

    public List<JsonObject> balances(TrybitCredentials credentials) {
        return response(historyClient, credentials, "/merchant/wallet/balance/all", null,
                new TypeToken<TrybitApiResponse<List<JsonObject>>>() {}).result();
    }

    public TrybitInvoice getInvoice(TrybitCredentials credentials, String invoiceId) {
        List<TrybitInvoice> invoices = request(credentials, "/invoice/merchant/info", Map.of("uuids", List.of(invoiceId)),
                new TypeToken<TrybitApiResponse<List<TrybitInvoice>>>() {});
        if (invoices.size() != 1 || invoices.getFirst() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "TryBit invoice not found");
        }
        return invoices.getFirst();
    }

    public List<TrybitInvoice> listInvoices(TrybitCredentials credentials, LocalDate start, LocalDate end, int offset, int limit) {
        return listInvoices(paymentClient, credentials, start, end, offset, limit).result();
    }

    public TrybitApiResponse<List<TrybitInvoice>> listInvoicePage(
            TrybitCredentials credentials, LocalDate start, LocalDate end, int offset, int limit
    ) {
        return listInvoices(historyClient, credentials, start, end, offset, limit);
    }

    private TrybitApiResponse<List<TrybitInvoice>> listInvoices(
            YtSyncRestClient client, TrybitCredentials credentials, LocalDate start, LocalDate end, int offset, int limit
    ) {
        return response(client, credentials, LIST_PATH, Map.of(
                "start", start.format(LIST_DATE), "end", end.format(LIST_DATE), "offset", offset, "limit", limit
        ), new TypeToken<>() {});
    }

    private <T> T request(TrybitCredentials credentials, String path, Object body, TypeToken<TrybitApiResponse<T>> type) {
        return response(paymentClient, credentials, path, body, type).result();
    }

    private <T> TrybitApiResponse<T> response(
            YtSyncRestClient client, TrybitCredentials credentials, String path, Object body, TypeToken<TrybitApiResponse<T>> type
    ) {
        RestAnswer<TrybitApiResponse<T>> answer;
        try {
            answer = client.fetchFromApi(HttpMethod.POST, path,
                    Map.of("Authorization", "Token " + credentials.apiKey()), body, type);
        } catch (JsonParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid TryBit response");
        }
        var response = client == historyClient ? ReadFailure.require(answer) : answer.getResponse();
        if (answer.getStatus() < 200 || answer.getStatus() >= 300 || response == null
                || !"success".equals(response.status()) || response.result() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "TryBit API request failed");
        }
        return response;
    }

    @PreDestroy
    @Override
    public void close() throws IOException {
        try (paymentClient; historyClient) {
            // Each client owns its pool.
        }
    }
}
