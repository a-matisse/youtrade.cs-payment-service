package cs.youtrade.payment.util.gson;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonNull;
import cs.youtrade.payment.api.event.UserPaymentProcedureDto;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PaymentEventJson {
    private static final Gson GSON = GsonConfig.createGson();
    private static final Gson EXPLICIT_NULLS = new GsonBuilder().serializeNulls().create();

    public static String serialize(UserPaymentProcedureDto event) {
        var payload = GSON.toJsonTree(event).getAsJsonObject();
        if (event.getFinance() != null && event.getFinance().fees() == null) {
            payload.getAsJsonObject("finance").add("fees", JsonNull.INSTANCE);
        }
        return EXPLICIT_NULLS.toJson(payload);
    }
}
