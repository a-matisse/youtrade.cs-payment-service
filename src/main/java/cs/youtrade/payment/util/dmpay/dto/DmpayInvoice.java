package cs.youtrade.payment.util.dmpay.dto;

import com.google.gson.annotations.SerializedName;
import java.math.BigDecimal;

public record DmpayInvoice(String id, @SerializedName("order_id") String orderId, String status,
                            @SerializedName("amount_rub") BigDecimal amount,
                            @SerializedName("fee_rub") BigDecimal fee,
                            @SerializedName("payout_rub") BigDecimal payout, BigDecimal rate,
                            @SerializedName("amount_usdt") BigDecimal net,
                            @SerializedName("payment_url") String url,
                            @SerializedName("created_at") String createdAt,
                            @SerializedName("expires_at") String expiresAt,
                            @SerializedName("paid_at") String paidAt) {
    @Override
    public String toString() {
        return "DmpayInvoice[redacted]";
    }
}
