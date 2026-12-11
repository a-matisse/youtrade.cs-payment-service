package cs.youtrade.payment.controller.dto;

import cs.youtrade.payment.api.TopUpType;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;

@Value
@Builder
public class UserPaymentCreateDto {
    String id;
    BigDecimal amount;
    TopUpType type;
    String url;
}
