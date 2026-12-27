package cs.youtrade.payment.finance.dto;

import cs.youtrade.payment.util.finance.MoneyMath;

import java.math.BigDecimal;

import static cs.youtrade.payment.finance.provider.FinanceFields.isCurrency;

public record WalletBalance(String currency, String network, String total, String withdrawable,
                            String frozen, String pending, String composition) {
    public static WalletBalance of(String currency, String network, BigDecimal total, BigDecimal withdrawable,
                                   BigDecimal frozen, BigDecimal pending, String composition) {
        if (!isCurrency(currency) || total == null) throw new IllegalArgumentException("Invalid balance");
        return new WalletBalance(currency, network, exact(total), exact(withdrawable), exact(frozen),
                exact(pending), composition);
    }

    private static String exact(BigDecimal amount) {
        return amount == null ? null : MoneyMath.plain(MoneyMath.exact(amount));
    }
}
