package cs.youtrade.payment.util.finance;

import cs.youtrade.payment.api.finance.FinanceMoney;
import cs.youtrade.payment.api.finance.PaymentFinance;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PaymentAmounts {
    public static boolean supported(BigDecimal amount, PaymentFinance finance) {
        return MoneyMath.fits(amount) && supported(finance.customerAmount())
                && supported(finance.merchantAmount()) && supported(finance.expectedMerchantAmount())
                && (finance.conversion() == null || MoneyMath.fits(new BigDecimal(finance.conversion().rate())))
                && (finance.fees() == null || finance.fees().stream().allMatch(PaymentAmounts::supported));
    }

    private static boolean supported(FinanceMoney money) {
        return money == null || (MoneyMath.fits(new BigDecimal(money.amount()))
                && (money.amountUsd() == null || MoneyMath.fits(new BigDecimal(money.amountUsd()))));
    }
}
