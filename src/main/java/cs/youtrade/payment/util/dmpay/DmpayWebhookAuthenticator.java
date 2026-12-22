package cs.youtrade.payment.util.dmpay;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.util.dmpay.dto.DmpayNotification;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.HmacAlgorithms;
import org.apache.commons.codec.digest.HmacUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class DmpayWebhookAuthenticator {
    private static final Gson JSON = new Gson();
    private final PaymentProjects projects;

    public DmpayNotification verify(String project, byte[] body, String signature, String delivery) {
        var secret = projects.dmpay(project).webhookSecret();
        var expected = new HmacUtils(HmacAlgorithms.HMAC_SHA_256, secret.getBytes(StandardCharsets.UTF_8)).hmac(body);
        if (signature == null || !signature.matches("[0-9a-fA-F]{64}")
                || !MessageDigest.isEqual(expected, HexFormat.of().parseHex(signature))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid DMpay signature");
        }
        try {
            var notice = JSON.fromJson(new String(body, StandardCharsets.UTF_8), DmpayNotification.class);
            if (notice == null || notice.payment() == null || notice.id() == null
                    || !UUID.fromString(notice.id()).toString().equalsIgnoreCase(notice.id())
                    || delivery != null && !delivery.equals(notice.id())
                    || !("payment." + notice.payment().status()).equals(notice.event())) {
                throw new IllegalArgumentException();
            }
            return notice;
        } catch (IllegalArgumentException | JsonParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid DMpay notification");
        }
    }
}
