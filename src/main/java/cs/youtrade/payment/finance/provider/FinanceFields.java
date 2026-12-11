package cs.youtrade.payment.finance.provider;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import cs.youtrade.payment.api.finance.FinanceMoney;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FinanceFields {
    private static final int MAX_DECIMAL_PRECISION = 48;
    private static final int MAX_DECIMAL_SCALE = 30;
    private static final int MAX_INTEGER_DIGITS = 32;
    private static final int MAX_TEXT_LENGTH = 256;
    private static final int MAX_TRANSACTION_IDS = 100;
    private static final Pattern CURRENCY_CODE = Pattern.compile("[A-Z0-9][A-Z0-9._-]{0,19}");

    public static String text(JsonObject object, String field) {
        return text(object.get(field));
    }

    private static String text(JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            return null;
        }
        String value = element.getAsString();
        if (value.isBlank() || value.length() > MAX_TEXT_LENGTH || value.chars().anyMatch(Character::isISOControl)) {
            return null;
        }
        return value;
    }

    public static String id(JsonObject object, String field) {
        String value = text(object, field);
        if (value == null || "none".equalsIgnoreCase(value.strip()) || "null".equalsIgnoreCase(value.strip())) {
            return null;
        }
        return value;
    }

    public static JsonObject object(JsonObject object, String field) {
        JsonElement value = object.get(field);
        if (value == null || !value.isJsonObject()) {
            return new JsonObject();
        }
        return value.getAsJsonObject();
    }

    public static Boolean bool(JsonObject object, String field) {
        JsonElement value = object.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            return null;
        }
        return value.getAsBoolean();
    }

    public static BigDecimal decimal(JsonObject object, String field) {
        JsonElement element = object.get(field);
        if (element == null || !element.isJsonPrimitive() || element.getAsJsonPrimitive().isBoolean()) {
            return null;
        }
        String value = element.getAsString();
        if (value.length() > MAX_TEXT_LENGTH) {
            return null;
        }
        try {
            BigDecimal result = new BigDecimal(value);
            if (result.precision() <= MAX_DECIMAL_PRECISION && result.scale() <= MAX_DECIMAL_SCALE
                    && (long) result.precision() - result.scale() <= MAX_INTEGER_DIGITS) {
                return result;
            }
        } catch (NumberFormatException ignored) {
            // Invalid optional provider data cannot invalidate a legacy payment event.
        }
        return null;
    }

    public static BigDecimal positive(JsonObject object, String field) {
        BigDecimal value = decimal(object, field);
        if (value != null && value.signum() > 0) {
            return value;
        }
        return null;
    }

    public static FinanceMoney money(BigDecimal amount, String currency, BigDecimal usd, String source) {
        if (amount == null || amount.signum() <= 0 || !isCurrency(currency)) {
            return null;
        }
        if (usd != null) {
            return new FinanceMoney(plain(amount), currency, plain(usd), source);
        }
        return new FinanceMoney(plain(amount), currency, null, null);
    }

    public static FinanceMoney customer(BigDecimal amount, String currency, BigDecimal usd, String source) {
        FinanceMoney nativeAmount = money(amount, currency, usd, source);
        if (nativeAmount != null || usd == null) {
            return nativeAmount;
        }
        return money(usd, "USD", null, null);
    }

    public static boolean isCurrency(String currency) {
        return currency != null && CURRENCY_CODE.matcher(currency).matches();
    }

    public static String plain(BigDecimal amount) {
        return amount.stripTrailingZeros().toPlainString();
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

    public static Instant trybitTime(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.strip().replace(' ', 'T')).toInstant(ZoneOffset.UTC);
        } catch (DateTimeException ignored) {
            return null;
        }
    }

    public static String iso(Instant instant) {
        if (instant == null) {
            return null;
        }
        return instant.toString();
    }

    public static String epochSeconds(JsonObject object, String field) {
        BigDecimal epoch = positive(object, field);
        if (epoch == null) {
            return null;
        }
        try {
            return Instant.ofEpochSecond(epoch.longValueExact()).toString();
        } catch (DateTimeException | ArithmeticException ignored) {
            return null;
        }
    }

    public static List<String> transactionIds(JsonObject object, String field) {
        JsonElement element = object.get(field);
        if (element == null || !element.isJsonArray()) {
            return null;
        }
        var ids = new LinkedHashSet<String>();
        for (JsonElement item : element.getAsJsonArray()) {
            String id = text(item);
            if (id != null) {
                ids.add(id);
            }
            if (ids.size() >= MAX_TRANSACTION_IDS) {
                break;
            }
        }
        if (ids.isEmpty()) {
            return null;
        }
        return List.copyOf(ids);
    }
}
