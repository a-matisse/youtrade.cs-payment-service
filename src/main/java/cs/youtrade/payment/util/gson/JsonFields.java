package cs.youtrade.payment.util.gson;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class JsonFields {
    public static String text(JsonObject object, String field, int maxLength) {
        return text(object.get(field), maxLength);
    }

    public static String text(JsonElement element, int maxLength) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            return null;
        }
        String value = element.getAsString();
        if (value.length() > maxLength || value.isBlank() || value.chars().anyMatch(Character::isISOControl)) {
            return null;
        }
        return value;
    }

    public static BigDecimal decimal(JsonObject object, String field, int maxLength) {
        JsonElement element = object.get(field);
        if (element == null || !element.isJsonPrimitive() || element.getAsJsonPrimitive().isBoolean()) {
            return null;
        }
        String value = element.getAsString();
        if (value.length() > maxLength) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static Instant instant(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeException ignored) {
            return null;
        }
    }
}
