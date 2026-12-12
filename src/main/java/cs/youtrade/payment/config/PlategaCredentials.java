package cs.youtrade.payment.config;

import java.net.URI;
import java.util.UUID;

public record PlategaCredentials(UUID merchantId, String secret, URI returnUrl, URI failedUrl) {
    public boolean configured() {
        return merchantId != null && secret != null && !secret.isBlank();
    }

    public boolean paymentConfigured() {
        return configured() && validReturnUrl(returnUrl) && validReturnUrl(failedUrl);
    }

    private static boolean validReturnUrl(URI url) {
        return url != null && "https".equalsIgnoreCase(url.getScheme())
                && url.getHost() != null && url.getUserInfo() == null;
    }

    @Override
    public String toString() {
        return "PlategaCredentials[redacted]";
    }
}
