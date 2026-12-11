package cs.youtrade.payment.util.trybit.dto;

import com.google.gson.JsonObject;
import com.google.gson.annotations.JsonAdapter;

import java.math.BigDecimal;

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
    public TrybitInvoice(String uuid, String link, String status, String orderId, BigDecimal amountUsd, String dateFinished) {
        this(uuid, link, status, orderId, amountUsd, dateFinished, new JsonObject());
    }

    @Override
    public String toString() {
        return "TrybitInvoice[redacted]";
    }
}
