package cs.youtrade.payment.util.platega;

import cs.youtrade.payment.config.PaymentProjects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class PlategaWebhookAuthenticator {
    private final PaymentProjects projects;

    public UUID authenticate(String project, String merchantHeader, String secretHeader) {
        var credentials = projects.platega(project);
        var merchantId = credentials.merchantId();
        if (!merchantId.toString().equalsIgnoreCase(merchantHeader) || !secretMatches(credentials.secret(), secretHeader)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Platega callback credentials");
        }
        return merchantId;
    }

    private static boolean secretMatches(String expected, String received) {
        return received != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                received.getBytes(StandardCharsets.UTF_8));
    }
}
