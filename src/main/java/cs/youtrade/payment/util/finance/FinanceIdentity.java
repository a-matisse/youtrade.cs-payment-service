package cs.youtrade.payment.util.finance;

import com.google.gson.Gson;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.api.finance.FinanceKind;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FinanceIdentity {
    private static final Gson GSON = new Gson();

    public static String account(TopUpType provider, String accountId) {
        if (accountId == null || accountId.isBlank()) {
            return null;
        }
        String id = accountId;
        if (provider == TopUpType.HELEKET) {
            id = id.toLowerCase(Locale.ROOT);
        }
        return provider.name().toLowerCase(Locale.ROOT) + "-" + digest(List.of(provider.name(), id));
    }

    public static String movement(String project, TopUpType provider, String account, String providerInvoiceId) {
        return "credit-" + digest(List.of(project, provider.name(), account, providerInvoiceId, FinanceKind.CREDIT.name()));
    }

    public static String digest(List<String> values) {
        return HexFormat.of().formatHex(sha256(GSON.toJson(values)));
    }

    public static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
