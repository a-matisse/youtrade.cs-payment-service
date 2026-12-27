package cs.youtrade.payment.finance.provider;

import cs.youtrade.payment.util.trybit.TrybitCommunicationEndpoint;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.finance.FinanceWallets;
import cs.youtrade.payment.finance.FinanceWindow;
import cs.youtrade.payment.finance.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

import static cs.youtrade.payment.finance.dto.Availability.*;
import static cs.youtrade.payment.finance.provider.FinanceFields.*;

@Component
@RequiredArgsConstructor
public class TrybitSource implements FinancialSource {
    private final TrybitFinanceProvider invoices;
    private final TrybitCommunicationEndpoint endpoint;
    private final PaymentProjects projects;
    private final FinanceWallets wallets;

    @Override
    public String code() {
        return invoices.type().name();
    }

    @Override
    public Capability capability(String project) {
        boolean isolated = projects.hasTrybit(project)
                && FinanceWallets.dedicated(wallets.trybit(), project, projects.trybit(project).shopId());
        return Capability.merchant(project, code(), invoices.account(project), isolated, UNVERIFIED, "PAYOUT_EXPORT_REQUIRED");
    }

    @Override
    public List<WalletBalance> balances(Capability source) {
        return endpoint.balances(projects.trybit(source.project())).stream().map(item -> {
            var currency = object(item, "currency");
            String network = text(object(currency, "obj_network"), "code");
            return WalletBalance.of(text(currency, "code"), network, exactField(item, "balance_crypto"),
                    exactField(item, "available_balance"), null, null, "WITHDRAWABLE_SUBSET");
        }).toList();
    }

    @Override
    public SourcePage read(Capability source, StreamType stream, FinanceWindow window, String cursor) {
        return InvoiceMovements.read(invoices, source, window, cursor);
    }
}
