package cs.youtrade.payment.util.heleket;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.codec.digest.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;

@Log4j2
public class HeleketSignatureProcessor {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static String generateSignature(String json, String heleketAPI) {
        String base64Data = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        return DigestUtils.md5Hex(base64Data + heleketAPI);
    }

    static String escapeForwardSlashes(String json) {
        return json.replace("/", "\\/");
    }

    public static boolean validateSignature(String jsonInput, String heleketAPI) {
        try {
            TypeReference<LinkedHashMap<String, Object>> typeRef = new TypeReference<>() {};
            var body = MAPPER.readValue(jsonInput, typeRef);
            if (!(body.remove("sign") instanceof String signature)) {
                return false;
            }

            // PHP json_encode with JSON_UNESCAPED_UNICODE still escapes forward slashes.
            String json = escapeForwardSlashes(MAPPER.writeValueAsString(body));
            String hash = generateSignature(json, heleketAPI);
            return MessageDigest.isEqual(
                    hash.getBytes(StandardCharsets.UTF_8),
                    signature.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
            );

        } catch (Exception e) {
            log.error("Signature validation failed", e);
            return false;
        }
    }
}
