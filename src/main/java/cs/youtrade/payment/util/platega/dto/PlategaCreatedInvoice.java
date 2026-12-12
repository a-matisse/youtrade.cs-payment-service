package cs.youtrade.payment.util.platega.dto;

import java.util.UUID;

public record PlategaCreatedInvoice(UUID transactionId, String checkoutUrl) {
    @Override
    public String toString() {
        return "PlategaCreatedInvoice[transactionId=" + transactionId + "]";
    }
}
