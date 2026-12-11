package cs.youtrade.payment.finance.provider;

import cs.youtrade.payment.finance.dto.FinanceInvoice;

import java.util.List;

public record ProviderPage(List<FinanceInvoice> invoices, String nextCursor) {
    public static final int MAX_ROWS = 100;
}
