package cs.youtrade.payment.util.trybit.dto;

import com.google.gson.JsonObject;
import com.google.gson.annotations.JsonAdapter;

import cs.youtrade.payment.api.PaymentStatus;

import java.math.BigDecimal;
import java.util.Map;

@JsonAdapter(TrybitInvoiceDeserializer.class)
public record TrybitInvoice(
        String uuid,
        String link,
        String status,
        String orderId,
        BigDecimal amountUsd,
        String dateFinished,
        JsonObject details
) {
    private static final Map<String, PaymentStatus> INVOICE_STATUSES = Map.of(
            "paid", PaymentStatus.COMPLETED,
            "overpaid", PaymentStatus.COMPLETED,
            "created", PaymentStatus.PENDING,
            "partial", PaymentStatus.PENDING,
            "canceled", PaymentStatus.CANCELLED,
            "failed", PaymentStatus.CANCELLED
    );

    public static PaymentStatus paymentStatus(String status) {
        return status == null ? null : INVOICE_STATUSES.get(status);
    }

    public TrybitInvoice(String uuid, String link, String status, String orderId, BigDecimal amountUsd, String dateFinished) {
        this(uuid, link, status, orderId, amountUsd, dateFinished, new JsonObject());
    }

    @Override
    public String toString() {
        return "TrybitInvoice[redacted]";
    }
}
