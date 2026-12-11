package cs.youtrade.payment.util.communication;

import org.apache.hc.client5.http.impl.DefaultHttpRequestRetryStrategy;
import org.apache.hc.core5.http.HttpRequest;
import org.apache.hc.core5.http.HttpResponse;
import org.apache.hc.core5.http.protocol.HttpContext;
import org.apache.hc.core5.http.protocol.HttpCoreContext;
import org.apache.hc.core5.util.TimeValue;

import java.io.IOException;

public final class ReadOnlyPostRetryStrategy extends DefaultHttpRequestRetryStrategy {
    private final String endpoint;

    public ReadOnlyPostRetryStrategy(String endpoint) {
        super(1, TimeValue.ofSeconds(1));
        this.endpoint = endpoint;
    }

    @Override
    public boolean retryRequest(HttpRequest request, IOException exception, int execCount, HttpContext context) {
        return false;
    }

    @Override
    public boolean retryRequest(HttpResponse response, int execCount, HttpContext context) {
        var request = HttpCoreContext.cast(context).getRequest();
        return request != null && HttpMethod.POST.name().equals(request.getMethod())
                && request.getPath().endsWith(endpoint) && super.retryRequest(response, execCount, context);
    }
}
