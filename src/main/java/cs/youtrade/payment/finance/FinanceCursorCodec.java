package cs.youtrade.payment.finance;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

@Component
public class FinanceCursorCodec {
    private static final Gson GSON = new Gson();
    private static final String HMAC = "HmacSHA256";
    private static final int MIN_KEY_BYTES = 32;
    private static final int MAX_CURSOR_LENGTH = 4096;
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private final byte[] secret;

    public FinanceCursorCodec(FinanceProperties properties) {
        String value = properties.cursorSecret();
        if (value == null || value.isBlank()) {
            this.secret = new byte[0];
        } else {
            this.secret = value.getBytes(StandardCharsets.UTF_8);
        }
    }

    public void requireConfigured() {
        if (secret.length < MIN_KEY_BYTES) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Finance cursor signing is unavailable");
        }
    }

    public String encode(Object cursor) {
        String encoded = ENCODER.encodeToString(GSON.toJson(cursor).getBytes(StandardCharsets.UTF_8));
        String value = encoded + "." + ENCODER.encodeToString(sign(encoded));
        if (value.length() > MAX_CURSOR_LENGTH) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Oversized finance cursor");
        }
        return value;
    }

    public FinanceCursor decode(String value, String scope) {
        var result = decodeSigned(value, FinanceCursor.class);
        if (!result.validFor(scope)) throw invalid();
        return result;
    }

    <T> T decodeSigned(String value, Class<T> type) {
        if (value.isBlank() || value.length() > MAX_CURSOR_LENGTH) {
            throw invalid();
        }
        String[] parts = value.split("\\.", -1);
        try {
            if (parts.length != 2 || !MessageDigest.isEqual(sign(parts[0]), DECODER.decode(parts[1]))) {
                throw invalid();
            }
            String json = new String(DECODER.decode(parts[0]), StandardCharsets.UTF_8);
            var result = GSON.fromJson(json, type);
            if (result == null) {
                throw invalid();
            }
            return result;
        } catch (IllegalArgumentException | JsonParseException e) {
            throw invalid();
        }
    }

    public static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid finance cursor; restart the period");
    }

    private byte[] sign(String payload) {
        requireConfigured();
        try {
            var mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(secret, HMAC));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Finance cursor signing is not available", e);
        }
    }
}
