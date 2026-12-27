package cs.youtrade.payment.finance.provider;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.api.finance.FinanceDirection;
import cs.youtrade.payment.api.finance.FinanceKind;
import cs.youtrade.payment.api.finance.FinanceMoney;
import cs.youtrade.payment.service.dmpay.DmpayBinding;
import cs.youtrade.payment.service.dmpay.DmpayFinanceMapper;
import cs.youtrade.payment.util.communication.ReadFailure;
import cs.youtrade.payment.util.dmpay.DmpayEndpoint;
import cs.youtrade.payment.util.dmpay.dto.DmpayInvoice;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.util.gson.GsonConfig;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.finance.FinanceWallets;
import cs.youtrade.payment.finance.FinanceWindow;
import cs.youtrade.payment.finance.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import static cs.youtrade.payment.finance.dto.Availability.*;
import static cs.youtrade.payment.finance.provider.FinanceFields.*;
import static cs.youtrade.payment.config.PaymentProjectProperties.TWISTER_PAY;
import static cs.youtrade.payment.finance.dto.MovementStatus.*;
import static cs.youtrade.payment.util.gson.JsonFields.instant;

@Component
@RequiredArgsConstructor
public class DmpaySource implements FinancialSource {
    private static final Gson GSON = GsonConfig.createGson();
    private final PaymentProjects projects;
    private final FinanceWallets wallets;
    private final DmpayEndpoint endpoint;

    @Override
    public String code() {
        return TopUpType.DMPAY.name();
    }

    @Override
    public Capability capability(String project) {
        if (!TWISTER_PAY.equals(project)) return Capability.unavailable(project, code(), NOT_SUPPORTED);
        if (!projects.hasDmpay(project)) return Capability.unavailable(project, code(), NOT_CONFIGURED);
        if (wallets.dmpayKey() == null || wallets.dmpayKey().isBlank()) {
            return Capability.unavailable(project, code(), NOT_CONFIGURED);
        }
        if (!wallets.independentDmpayKey(projects.dmpay(project).apiKey())) {
            return Capability.unavailable(project, code(), RESTRICTED);
        }
        var owner = wallets.dmpayOwner();
        if (owner == null || owner.isBlank()) return Capability.unavailable(project, code(), RESTRICTED);
        return new Capability(project, code(), FinanceIdentity.account(TopUpType.DMPAY, owner), "DEDICATED_OWNER",
                AVAILABLE, AVAILABLE, UNVERIFIED, List.of(StreamType.PAYMENTS, StreamType.TRANSACTIONS),
                List.of("OFFSET_FULL_SCAN", "DEPOSIT_MAY_DUPLICATE_PAYMENT", "EXTERNAL_PAYOUTS_UNVERIFIED"));
    }

    private String verifiedKey() {
        var user = object(endpoint.owner(wallets.dmpayKey()), "user");
        if (!user.has("id") || !user.get("id").isJsonPrimitive()
                || !wallets.dmpayOwner().equals(user.get("id").getAsString())) throw new ReadFailure(403, 60);
        return wallets.dmpayKey();
    }

    @Override
    public List<WalletBalance> balances(Capability source) {
        var row = endpoint.balance(verifiedKey());
        return List.of(WalletBalance.of("USDT", null, exactField(row, "balance"), null, null,
                exactField(row, "hold_usdt"), "PENDING_EXCLUDED"));
    }

    @Override
    public SourcePage read(Capability source, StreamType stream, FinanceWindow window, String cursor) {
        int offset = cursor == null ? 0 : Integer.parseInt(cursor);
        boolean payments = stream == StreamType.PAYMENTS;
        var response = endpoint.page(verifiedKey(), payments, offset, ProviderPage.MAX_ROWS);
        int total = exactField(response, "total").intValueExact();
        var items = response.getAsJsonArray("items");
        int next = Math.addExact(offset, items.size());
        if (offset != exactField(response, "offset").intValueExact() || next > total
                || items.size() > ProviderPage.MAX_ROWS || items.isEmpty() && next < total) {
            throw new IllegalArgumentException("Invalid DMpay page");
        }
        var rows = new ArrayList<Movement>();
        for (var item : items) {
            var data = item.getAsJsonObject();
            var row = payments ? payment(source, data) : transaction(source, data);
            rows.add(row);
        }
        String continuation = next < total ? Integer.toString(next) : null;
        return new SourcePage(rows, continuation);
    }

    private Movement payment(Capability source, JsonObject row) {
        var invoice = GSON.fromJson(row, DmpayInvoice.class);
        String prefix = source.project() + ":";
        var order = id(row, "order_id");
        if (order == null || !order.startsWith(prefix) || order.length() <= prefix.length()) {
            throw new ReadFailure(403, 60);
        }
        var binding = DmpayBinding.verify(invoice, order);
        var data = DmpayFinanceMapper.details(source.project(), binding, invoice);
        var status = switch (invoice.status()) {
            case "paid" -> HELD;
            case "credited" -> SUCCEEDED;
            case "expired", "cancelled" -> CANCELLED;
            default -> PENDING;
        };
        var movementId = FinanceIdentity.movement(source.project(), TopUpType.DMPAY, data.providerAccountId(),
                data.providerInvoiceId());
        var occurred = status == SUCCEEDED ? instant(text(row, "credited_at")) : null;
        return Movement.from(source, data.providerInvoiceId(), FinanceKind.CREDIT, FinanceDirection.IN)
                .movementId(movementId).orderId(order.substring(prefix.length())).status(status)
                .providerStatus(invoice.status()).createdAt(instant(binding.created())).occurredAt(occurred)
                .original(FinanceMoney.fromAmounts(binding.amount(), "RUB", null, null))
                .expected(data.expectedMerchantAmount()).actual(data.merchantAmount()).fees(data.fees())
                .conversion(data.conversion()).build();
    }

    private Movement transaction(Capability source, JsonObject row) {
        var amount = exactField(row, "amount_usdt");
        String type = text(row, "type");
        String raw = text(row, "status");
        var status = switch (String.valueOf(raw)) {
            case "completed" -> SUCCEEDED;
            case "pending", "processing" -> PENDING;
            case "failed" -> FAILED;
            case "cancelled" -> CANCELLED;
            default -> UNKNOWN;
        };
        var kind = switch (String.valueOf(type)) {
            case "adjustment" -> FinanceKind.ADJUSTMENT;
            case "deposit" -> FinanceKind.DEPOSIT;
            case "order", "code" -> FinanceKind.PURCHASE;
            default -> FinanceKind.OTHER;
        };
        var direction = switch (kind) {
            case ADJUSTMENT -> amount.signum() < 0 ? FinanceDirection.OUT : FinanceDirection.IN;
            case PURCHASE -> FinanceDirection.OUT;
            case DEPOSIT -> FinanceDirection.IN;
            default -> FinanceDirection.UNKNOWN;
        };
        var original = FinanceMoney.fromAmounts(amount.abs(), "USDT", null, null);
        FinanceMoney actual = null;
        String limitation = null;
        if (kind == FinanceKind.DEPOSIT) limitation = "POSSIBLE_DUPLICATE";
        else if (kind == FinanceKind.OTHER) limitation = "UNCLASSIFIED";
        else if (status == SUCCEEDED) {
            actual = "order".equals(type) ? money(exactField(row, "charged_usdt"), "USDT", null, null) : original;
            if (actual == null) limitation = "TOTAL_DEBIT_UNKNOWN";
        }
        var occurred = status == SUCCEEDED ? instant(text(row, "completed_at")) : null;
        return Movement.from(source, id(row, "id"), kind, direction).status(status).providerStatus(raw)
                .createdAt(instant(text(row, "created_at"))).occurredAt(occurred)
                .original(original).actual(actual).limitation(limitation).build();
    }
}
