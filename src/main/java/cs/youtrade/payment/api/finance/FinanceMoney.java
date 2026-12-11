package cs.youtrade.payment.api.finance;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FinanceMoney(String amount, String currency, String amountUsd, String valuationSource) {
}
