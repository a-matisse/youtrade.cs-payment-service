package cs.youtrade.payment.util.finance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

public class MoneyMathTest {
    @Test
    void dividesBeforeFinalRounding() {
        var third = MoneyMath.divide(BigDecimal.ONE, BigDecimal.valueOf(3));
        assertEquals(40, third.scale());
        assertEquals("0.33333333333333333333", MoneyMath.plain(MoneyMath.store(third)));
        assertEquals("1", MoneyMath.plain(MoneyMath.store(MoneyMath.multiply(third, BigDecimal.valueOf(3)))));
    }

    @ParameterizedTest
    @CsvSource({"1.000000000000000000005,1.00000000000000000000",
            "1.000000000000000000015,1.00000000000000000002"})
    void roundsTiesToEven(String input, String expected) {
        assertEquals(new BigDecimal(expected), MoneyMath.store(new BigDecimal(input)));
        assertThrows(ArithmeticException.class, () -> MoneyMath.exact(new BigDecimal(input)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.00000000000000000001", "99999999999999999999.99999999999999999999"})
    void acceptsExactLimits(String value) {
        var amount = new BigDecimal(value);
        assertTrue(MoneyMath.fits(amount));
        assertEquals(value, MoneyMath.plain(MoneyMath.exact(amount)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1E20", "99999999999999999999.999999999999999999995", "1E2147483647"})
    void rejectsOverflowIncludingRoundingCarry(String input) {
        var value = new BigDecimal(input);
        assertFalse(MoneyMath.fits(value));
        assertThrows(ArithmeticException.class, () -> MoneyMath.store(value));
    }
}
