package cs.youtrade.payment.api.finance;

public record FinanceConversion(String fromCurrency, String toCurrency, String rate) {
}
