package cs.youtrade.payment.util.finance;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MoneyMath {
    private static final int PRECISION = 40;
    private static final int SCALE = 20;
    private static final int DIVISION_SCALE = 40;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_EVEN;

    public static BigDecimal divide(BigDecimal numerator, BigDecimal denominator) {
        return numerator.divide(denominator, DIVISION_SCALE, ROUNDING);
    }

    public static BigDecimal multiply(BigDecimal left, BigDecimal right) {
        return left.multiply(right);
    }

    public static boolean canInvert(BigDecimal rate) {
        // The smallest positive unit has a reciprocal with 21 integer digits.
        return rate.compareTo(BigDecimal.ONE.scaleByPowerOfTen(SCALE - PRECISION)) > 0;
    }

    public static BigDecimal store(BigDecimal value) {
        return checked(value, ROUNDING);
    }

    public static BigDecimal exact(BigDecimal value) {
        return checked(value, RoundingMode.UNNECESSARY);
    }

    private static BigDecimal checked(BigDecimal value, RoundingMode rounding) {
        if (value.signum() == 0) return BigDecimal.ZERO.setScale(SCALE);
        long digits = (long) value.precision() - value.scale();
        if (digits > PRECISION - SCALE) throw new ArithmeticException("Amount exceeds NUMERIC(40,20)");
        if (digits < -SCALE) {
            if (rounding == RoundingMode.UNNECESSARY) throw new ArithmeticException("Amount below accounting scale");
            return BigDecimal.ZERO.setScale(SCALE);
        }
        var result = value.setScale(SCALE, rounding);
        if (result.precision() > PRECISION) throw new ArithmeticException("Amount exceeds NUMERIC(40,20)");
        return result;
    }

    public static boolean fits(BigDecimal value) {
        if (value == null) return false;
        try {
            exact(value);
            return true;
        } catch (ArithmeticException ex) {
            return false;
        }
    }

    public static BigDecimal compact(BigDecimal value) {
        var normalized = value.stripTrailingZeros();
        return normalized.scale() < 0 ? normalized.setScale(0) : normalized;
    }

    public static String plain(BigDecimal value) {
        return compact(value).toPlainString();
    }
}
