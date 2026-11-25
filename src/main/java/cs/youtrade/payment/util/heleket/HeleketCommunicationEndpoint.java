package cs.youtrade.payment.util.heleket;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import cs.youtrade.payment.config.HeleketCredentials;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.controller.heleket.dto.HeleketPaymentCreateAnsDto;
import cs.youtrade.payment.util.communication.HttpMethod;
import cs.youtrade.payment.util.communication.RestAnswer;
import cs.youtrade.payment.util.communication.YtSyncRestClient;
import cs.youtrade.payment.util.gson.GsonConfig;
import cs.youtrade.payment.util.heleket.dto.HeleketPaymentCreateDto;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Map;

import static cs.youtrade.payment.util.heleket.HeleketSignatureProcessor.escapeForwardSlashes;
import static cs.youtrade.payment.util.heleket.HeleketSignatureProcessor.generateSignature;

@Component
public class HeleketCommunicationEndpoint {
    private static final Gson GSON = GsonConfig.createGson();
    private final PaymentProjects projects;
    private final String callbackUrl;
    private final YtSyncRestClient client;

    public HeleketCommunicationEndpoint(
            PaymentProjects projects,
            @Value("${youtrade.payment.heleket.base-url}") String baseUrl,
            @Value("${youtrade.payment.heleket.callback-base-url}") String callbackUrl
    ) {
        this.projects = projects;
        this.callbackUrl = callbackUrl.endsWith("/") ? callbackUrl.substring(0, callbackUrl.length() - 1) : callbackUrl;
        this.client = new YtSyncRestClient(baseUrl);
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
        var answer = postSigned("/payment/info", credentials, Map.of("uuid", uuid));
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
        String json = escapeForwardSlashes(GSON.toJson(body));
        var headers = Map.of(
                "merchant", credentials.merchantId(),
                "sign", generateSignature(json, credentials.apiKey())
        );
        return client.fetchFromApi(HttpMethod.POST, path, headers,
                new StringEntity(json, ContentType.APPLICATION_JSON), new TypeToken<>() {});
    }
}
