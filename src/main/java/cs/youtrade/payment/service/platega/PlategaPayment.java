package cs.youtrade.payment.service.platega;

import cs.youtrade.payment.api.PaymentRate;

import java.math.BigDecimal;

public record PlategaPayment(BigDecimal amountUsd, BigDecimal amountRub, PaymentRate quote, String url) {
    @Override
    public String toString() {
        return "PlategaPayment[redacted]";
    }
}
