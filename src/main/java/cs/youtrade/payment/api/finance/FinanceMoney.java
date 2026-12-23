package cs.youtrade.payment.api.finance;

import com.fasterxml.jackson.annotation.JsonInclude;
import cs.youtrade.payment.util.finance.MoneyMath;

import java.math.BigDecimal;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FinanceMoney(String amount, String currency, String amountUsd, String valuationSource) {
    public static FinanceMoney fromAmounts(BigDecimal amount, String currency, BigDecimal amountUsd, String valuationSource) {
        String original = MoneyMath.plain(amount);
        if (amountUsd == null) {
            return new FinanceMoney(original, currency, null, null);
        }
        return new FinanceMoney(original, currency, MoneyMath.plain(amountUsd), valuationSource);
    }
}
