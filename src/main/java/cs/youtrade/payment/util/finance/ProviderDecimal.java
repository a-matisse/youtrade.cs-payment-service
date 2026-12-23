package cs.youtrade.payment.util.finance;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ProviderDecimal {
    private static final int MAX_PRECISION = 48;
    private static final int MAX_SCALE = 30;
    private static final int MAX_INTEGER_DIGITS = 32;

    public static boolean supported(BigDecimal value) {
        return value != null && value.precision() <= MAX_PRECISION && value.scale() <= MAX_SCALE
                && (long) value.precision() - value.scale() <= MAX_INTEGER_DIGITS;
    }
}
