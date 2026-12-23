package cs.youtrade.payment.service.dmpay;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;

public class DmpayRatesTest {
    @Test
    void rejectsTwentyOneIntegerDigits() {
        assertThrows(ArithmeticException.class,
                () -> DmpayRates.convert(BigDecimal.TEN, new BigDecimal("0.0000000000000000001")));
    }

    @Test
    void rejectsExcessiveSettlementInputEvenWhenPaddingIsZero() {
        var padded = BigDecimal.ONE.setScale(256);
        assertThrows(IllegalArgumentException.class,
                () -> DmpayRates.verifiedNet(BigDecimal.TEN, BigDecimal.TEN, padded));
    }
}
