package cs.youtrade.payment.finance.provider;

import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.util.platega.PlategaCommunicationEndpoint;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.finance.FinanceWallets;
import cs.youtrade.payment.finance.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

import static cs.youtrade.payment.finance.dto.Availability.*;
import static cs.youtrade.payment.finance.provider.FinanceFields.*;

@Component
@RequiredArgsConstructor
public class PlategaSource implements FinancialSource {
    private final PlategaCommunicationEndpoint endpoint;
    private final PaymentProjects projects;
    private final FinanceWallets wallets;

    @Override
    public String code() {
        return TopUpType.PLATEGA.name();
    }

    @Override
    public Capability capability(String project) {
        if (!projects.hasPlatega(project)) return Capability.unavailable(project, code(), NOT_CONFIGURED);
        String merchant = projects.platega(project).merchantId().toString();
        if (!FinanceWallets.dedicated(wallets.platega(), project, merchant)) {
            return Capability.unavailable(project, code(), RESTRICTED);
        }
        return new Capability(project, code(), FinanceIdentity.account(TopUpType.PLATEGA, merchant),
                "DEDICATED_MERCHANT", AVAILABLE, UNVERIFIED, UNVERIFIED, List.of(),
                List.of("EXPORT_CONTRACT_UNVERIFIED", "FROZEN_INCLUSION_UNKNOWN"));
    }

    @Override
    public List<WalletBalance> balances(Capability source) {
        return endpoint.balances(projects.platega(source.project())).stream()
                .map(item -> WalletBalance.of(text(item, "currency"), null, exactField(item, "amount"),
                        null, exactField(item, "frozenBalance"), null, "FROZEN_INCLUSION_UNKNOWN")).toList();
    }
}
