package cs.youtrade.payment.util.platega;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import cs.youtrade.payment.util.gson.GsonConfig;
import cs.youtrade.payment.util.platega.dto.PlategaInvoiceContext;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PlategaPayload {
    private static final String PREFIX = "ps-platega-v1:";
    private static final int MAX_PAYLOAD_LENGTH = 4096;
    private static final Gson GSON = GsonConfig.createGson();

    public static String encode(PlategaInvoiceContext context) {
        String value = PREFIX + GSON.toJson(context);
        if (!validLength(value)) {
            throw new IllegalArgumentException("Platega invoice context exceeds the payload size limit");
        }
        return value;
    }

    public static boolean matches(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    public static PlategaInvoiceContext decode(String value) {
        if (!matches(value) || !validLength(value)) {
            return null;
        }
        try {
            return GSON.fromJson(value.substring(PREFIX.length()), PlategaInvoiceContext.class);
        } catch (JsonParseException e) {
            return null;
        }
    }

    private static boolean validLength(String value) {
        return value.length() <= MAX_PAYLOAD_LENGTH;
    }
}
