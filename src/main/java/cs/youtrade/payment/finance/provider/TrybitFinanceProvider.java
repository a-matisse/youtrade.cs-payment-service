package cs.youtrade.payment.finance.provider;

import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.util.trybit.TrybitCommunicationEndpoint;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class TrybitFinanceProvider implements FinanceProvider {
    private final TrybitCommunicationEndpoint endpoint;
    private final PaymentProjects projects;

    @Override
    public TopUpType type() {
        return TopUpType.TRYBIT;
    }

    @Override
    public String account(String project) {
        if (!projects.hasTrybit(project)) {
            return null;
        }
        return FinanceIdentity.account(type(), projects.trybit(project).shopId());
    }

    @Override
    public ProviderPage fetch(String project, LocalDate from, LocalDate to, String cursor, Instant observedAt) {
        int offset = 0;
        if (cursor != null) {
            offset = Integer.parseInt(cursor);
        }
        var credentials = projects.trybit(project);
        var source = endpoint.listInvoicePage(credentials, from, to, offset, ProviderPage.MAX_ROWS);
        var entries = source.result();
        Integer total = source.allCount();
        long next = (long) offset + entries.size();
        if (offset < 0 || total == null || total < 0 || entries.size() > ProviderPage.MAX_ROWS
                || (!entries.isEmpty() && next > total) || (entries.isEmpty() && offset < total)
                || entries.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Invalid TryBit pagination");
        }
        String account = FinanceIdentity.account(type(), credentials.shopId());
        String nextCursor = null;
        if (next < total) {
            nextCursor = Long.toString(next);
        }
        var invoices = entries.stream().map(invoice -> TrybitFinanceMapper.map(project, account, invoice, observedAt)).toList();
        return new ProviderPage(invoices, nextCursor);
    }
}
