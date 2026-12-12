package cs.youtrade.payment.service.platega;

import java.math.BigDecimal;
import java.util.UUID;

public record PlategaCallback(UUID id, BigDecimal amount, String currency, String status,
                              BigDecimal paymentMethod, String payload, boolean directInvoice) {
    @Override
    public String toString() {
        return "PlategaCallback[id=" + id + "]";
    }
}
