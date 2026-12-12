package cs.youtrade.payment.controller.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import cs.youtrade.payment.api.PaymentRate;
import cs.youtrade.payment.api.TopUpType;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;

import java.math.BigDecimal;

@Value
@Builder
@ToString(onlyExplicitlyIncluded = true)
public class UserPaymentCreateDto {
    @ToString.Include
    String id;
    BigDecimal amount;
    @ToString.Include
    TopUpType type;
    String url;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    BigDecimal amountRub;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    PaymentRate quote;
}
