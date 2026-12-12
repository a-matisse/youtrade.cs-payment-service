package cs.youtrade.payment.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentRate(String fromCurrency, String toCurrency, BigDecimal rate,
                          PaymentRateSource source, String updatedAt) {
}
