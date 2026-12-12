package cs.youtrade.payment.controller.platega.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record PlategaNotification(UUID id, BigDecimal amount, String currency, String status,
                                  BigDecimal paymentMethod, String payload, UUID paymentLinkId,
                                  UUID subscriptionId, UUID refundId) {
    @Override
    public String toString() {
        return "PlategaNotification[id=" + id + "]";
    }
}
