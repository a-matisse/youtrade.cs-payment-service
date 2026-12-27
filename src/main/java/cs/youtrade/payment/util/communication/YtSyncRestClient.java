package cs.youtrade.payment.util.communication;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import cs.youtrade.payment.util.gson.GsonConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.java.Log;
import org.apache.hc.client5.http.HttpRequestRetryStrategy;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.util.Timeout;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Collections;
import java.util.Map;

@Log
@RequiredArgsConstructor
public class YtSyncRestClient implements AutoCloseable {
    private static final Gson gson = GsonConfig.createGson();
    private static final int HISTORY_POOL_SIZE = 2;
    private static final Timeout PAYMENT_LEASE_TIMEOUT = Timeout.ofSeconds(10);
    private static final Timeout HISTORY_LEASE_TIMEOUT = Timeout.ofSeconds(1);
    private static final Timeout RESPONSE_TIMEOUT = Timeout.ofSeconds(20);

    private final String baseUrl;
    private final CloseableHttpClient httpClient;

    public YtSyncRestClient(String baseUrl) {
        this(baseUrl, HttpClients.createDefault());
    }

    public static YtSyncRestClient forPayments(String baseUrl) {
        var client = providerClient(PAYMENT_LEASE_TIMEOUT).disableAutomaticRetries().build();
        return new YtSyncRestClient(baseUrl, client);
    }

    public static YtSyncRestClient forPaymentsWithoutRedirects(String baseUrl) {
        var client = providerClient(PAYMENT_LEASE_TIMEOUT).disableAutomaticRetries().disableRedirectHandling().build();
        return new YtSyncRestClient(baseUrl, client);
    }

    public static YtSyncRestClient forPayments(String baseUrl, HttpRequestRetryStrategy retryStrategy) {
        var client = providerClient(PAYMENT_LEASE_TIMEOUT).setRetryStrategy(retryStrategy).build();
        return new YtSyncRestClient(baseUrl, client);
    }

    public static YtSyncRestClient forHistory(String baseUrl) {
        var pool = PoolingHttpClientConnectionManagerBuilder.create()
                .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(Timeout.ofSeconds(3)).build())
                .setMaxConnTotal(HISTORY_POOL_SIZE)
                .setMaxConnPerRoute(HISTORY_POOL_SIZE)
                .build();
        var client = providerClient(HISTORY_LEASE_TIMEOUT).disableAutomaticRetries()
                .disableRedirectHandling().setConnectionManager(pool).build();
        return new YtSyncRestClient(baseUrl, client);
    }

    private static HttpClientBuilder providerClient(Timeout leaseTimeout) {
        return HttpClients.custom()
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectionRequestTimeout(leaseTimeout)
                        .setResponseTimeout(RESPONSE_TIMEOUT)
                        .build());
    }

    public void fetchFromApi(
            HttpMethod method, String endpoint) {
        fetchFromApi(
                method, endpoint, Collections.emptyMap(), Collections.emptyMap(), null, new TypeToken<Void>() {
                });
    }

    public <T> RestAnswer<T> fetchFromApi(
            HttpMethod method, String endpoint, TypeToken<T> type) {
        return fetchFromApi(
                method, endpoint, Collections.emptyMap(), Collections.emptyMap(), null, type);
    }

    public <T> RestAnswer<T> fetchFromApi(
            HttpMethod method, String endpoint, Object body, TypeToken<T> type) {
        return fetchFromApi(
                method, endpoint, Collections.emptyMap(), Collections.emptyMap(), body, type);
    }

    public <T> RestAnswer<T> fetchFromApi(
            HttpMethod method, String endpoint, Map<String, String> headers, Object body, TypeToken<T> type) {
        return fetchFromApi(
                method, endpoint, headers, Collections.emptyMap(), body, type);
    }

    public <T> RestAnswer<T> fetchFromApi(HttpMethod method, String endpoint, Map<String, String> headers, Map<String, String> params, TypeToken<T> type) {
        return fetchFromApi(
                method, endpoint, headers, params, null, type);
    }

    public <T> RestAnswer<T> fetchFromApi(HttpMethod method, String endpoint, Map<String, String> headers, Map<String, String> params, Object body, TypeToken<T> type) {
        try {
            ClassicHttpRequest request = new YtHttpRequestBuilder()
                    .setMethod(method)
                    .setBaseUrl(baseUrl)
                    .setEndpoint(endpoint)
                    .setHeaders(headers)
                    .setParams(params)
                    .setBody(body)
                    .build();
            return execute(request, type);
        } catch (IOException e) {
            return RestAnswer.getErrorAns();
        }
    }

    private <T> RestAnswer<T> execute(ClassicHttpRequest request, TypeToken<T> type) throws IOException {
        return httpClient.execute(request, response -> {
            HttpEntity entity = response.getEntity();
            int statusCode = response.getCode();
            if (statusCode < 200 || statusCode >= 300 || entity == null) {
                var header = response.getFirstHeader("Retry-After");
                String retryAfter = header == null ? null : header.getValue();
                return new RestAnswer<>(statusCode, null, retryAfter);
            }

            try (InputStream stream = entity.getContent();
                 InputStreamReader reader = new InputStreamReader(stream)) {
                T ans = gson.fromJson(reader, type);
                return new RestAnswer<>(statusCode, ans);
            }
        });
    }

    @Override
    public void close() throws IOException {
        httpClient.close();
    }
}
