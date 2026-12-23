package cs.youtrade.payment.util.platega.dto;

import cs.youtrade.payment.api.PaymentMethod;
import cs.youtrade.payment.util.finance.CalculationVersion;
import cs.youtrade.payment.util.finance.MoneyMath;

import java.math.BigDecimal;

public record PlategaInvoiceContext(String project, String orderId, PaymentMethod method,
                                    BigDecimal amountRub, BigDecimal rubToUsdt, String quotedAt, CalculationVersion calculation) {
    public BigDecimal accountAmountUsd() {
        var product = MoneyMath.multiply(amountRub, rubToUsdt);
        if (calculation == null) return product;
        return MoneyMath.store(product);
    }
}
