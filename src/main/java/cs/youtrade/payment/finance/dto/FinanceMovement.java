package cs.youtrade.payment.finance.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.api.finance.PaymentFinance;

public record FinanceMovement(String project, String invoiceId, TopUpType provider, @JsonUnwrapped PaymentFinance finance) {
}
