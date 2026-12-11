package cs.youtrade.payment.controller.heleket.dto;

import com.google.gson.annotations.SerializedName;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;

@Value
@Builder
public class HeleketPaymentDto {
    String uuid;
    @SerializedName("order_id")
    String orderId;
    BigDecimal amount;
    String status;
}
