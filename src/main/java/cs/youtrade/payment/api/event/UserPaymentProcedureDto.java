package cs.youtrade.payment.api.event;

import cs.youtrade.payment.api.PaymentStatus;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.api.finance.PaymentFinance;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;

@Value
@Builder
public class UserPaymentProcedureDto {
    String project;
    String id;
    BigDecimal amount;
    TopUpType type;
    PaymentStatus status;
    String paidAt;
    BigDecimal receivedAmountUsd;
    PaymentFinance finance;
}
