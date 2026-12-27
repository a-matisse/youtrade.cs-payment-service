package cs.youtrade.payment.finance.provider;

import com.google.gson.JsonObject;
import cs.youtrade.payment.api.finance.FinanceDirection;
import cs.youtrade.payment.api.finance.FinanceKind;
import cs.youtrade.payment.config.HeleketCredentials;
import cs.youtrade.payment.util.gson.JsonFields;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.finance.FinanceWallets;
import cs.youtrade.payment.finance.FinanceWindow;
import cs.youtrade.payment.finance.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static cs.youtrade.payment.finance.dto.Availability.*;
import static cs.youtrade.payment.finance.provider.FinanceFields.*;
import static cs.youtrade.payment.finance.dto.MovementStatus.*;

@Component
@RequiredArgsConstructor
public class HeleketSource implements FinancialSource {
    private final HeleketFinanceProvider invoices;
    private final HeleketCommunicationEndpoint endpoint;
    private final PaymentProjects projects;
    private final FinanceWallets wallets;

    @Override
    public String code() {
        return invoices.type().name();
    }

    @Override
    public Capability capability(String project) {
        if (!projects.hasHeleket(project)) return Capability.unavailable(project, code(), NOT_CONFIGURED);
        var merchant = projects.heleket(project).merchantId();
        boolean isolated = FinanceWallets.dedicated(wallets.heleket(), project, merchant);
        var payouts = wallets.payoutKey(project) == null ? NOT_CONFIGURED : AVAILABLE;
        if (!isolated) payouts = RESTRICTED;
        return Capability.merchant(project, code(), invoices.account(project), isolated, payouts, "PAYOUT_DEBIT_UNKNOWN");
    }

    @Override
    public List<WalletBalance> balances(Capability source) {
        var rows = new ArrayList<WalletBalance>();
        for (var group : endpoint.balances(projects.heleket(source.project()))) {
            var balance = group.getAsJsonObject().getAsJsonObject("balance");
            for (var value : balance.getAsJsonArray("merchant")) {
                var item = value.getAsJsonObject();
                rows.add(WalletBalance.of(text(item, "currency_code"), null, exactField(item, "balance"),
                        null, null, null, "MERCHANT_ONLY"));
            }
        }
        return rows;
    }

    @Override
    public SourcePage read(Capability source, StreamType stream, FinanceWindow window, String cursor) {
        if (stream == StreamType.INVOICES) return InvoiceMovements.read(invoices, source, window, cursor);
        var merchant = projects.heleket(source.project()).merchantId();
        var key = new HeleketCredentials(merchant, wallets.payoutKey(source.project()));
        var page = endpoint.listPayoutPage(key, window.from(), window.to(), cursor);
        String next = HeleketFinanceProvider.next(page, cursor);
        var rows = new ArrayList<Movement>();
        for (var item : page.getAsJsonArray("items")) rows.add(payout(source, item.getAsJsonObject()));
        return new SourcePage(rows, next);
    }

    private Movement payout(Capability source, JsonObject item) {
        String raw = text(item, "status");
        boolean finalized = Boolean.TRUE.equals(bool(item, "is_final"));
        var status = switch (String.valueOf(raw)) {
            case "paid" -> finalized ? SUCCEEDED : PENDING;
            case "process", "check" -> PENDING;
            case "fail", "system_fail" -> FAILED;
            case "cancel" -> CANCELLED;
            default -> UNKNOWN;
        };
        var tx = id(item, "txid");
        var txids = tx == null ? null : List.of(tx);
        var amount = money(exactField(item, "amount"), text(item, "currency"), null, null);
        var recipient = status == SUCCEEDED ? amount : null;
        return Movement.from(source, id(item, "uuid"), FinanceKind.WITHDRAWAL, FinanceDirection.OUT)
                .status(status).providerStatus(raw).createdAt(created(text(item, "created_at")))
                .original(amount).recipient(recipient).orderId(id(item, "order_id")).network(text(item, "network"))
                .transactionIds(txids).limitation("TOTAL_DEBIT_UNKNOWN").build();
    }

    private Instant created(String timestamp) {
        var instant = JsonFields.instant(timestamp);
        if (instant != null) return instant;
        return LocalDateTime.parse(timestamp.replace(' ', 'T')).toInstant(ZoneOffset.ofHours(3));
    }
}
