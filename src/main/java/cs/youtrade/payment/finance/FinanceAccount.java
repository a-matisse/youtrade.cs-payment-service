package cs.youtrade.payment.finance;

import cs.youtrade.payment.finance.provider.FinanceProvider;

public record FinanceAccount(FinanceProvider provider, String id) {
}
