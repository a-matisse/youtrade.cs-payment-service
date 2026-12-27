package cs.youtrade.payment.util.trybit.dto;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.Set;

public final class TrybitInvoiceDeserializer implements JsonDeserializer<TrybitInvoice> {
    private static final Set<String> FINANCE_FIELDS = Set.of(
            "amount_in_fiat", "fiat_currency",
            "created", "expiry_date", "currency", "amount_paid", "amount_paid_usd", "received", "received_usd",
            "tx_list", "test_mode", "side_commission", "side_commission_cc", "fee", "fee_usd", "service_fee", "service_fee_usd"
    );

    @Override
    public TrybitInvoice deserialize(JsonElement json, Type type, JsonDeserializationContext context) {
        if (!json.isJsonObject()) {
            throw new JsonParseException("Invalid TryBit invoice");
        }
        JsonObject invoice = json.getAsJsonObject();
        var details = new JsonObject();
        for (String field : FINANCE_FIELDS) {
            if (invoice.has(field)) {
                details.add(field, invoice.get(field));
            }
        }
        return new TrybitInvoice(context.deserialize(invoice.get("uuid"), String.class),
                context.deserialize(invoice.get("link"), String.class),
                context.deserialize(invoice.get("status"), String.class),
                context.deserialize(invoice.get("order_id"), String.class),
                context.deserialize(invoice.get("amount_usd"), BigDecimal.class),
                dateFinished(invoice), details);
    }

    private static String dateFinished(JsonObject invoice) {
        JsonElement date = invoice.get("date_finished");
        if (date == null || !date.isJsonPrimitive() || !date.getAsJsonPrimitive().isString()) {
            return null;
        }
        return date.getAsString();
    }
}
