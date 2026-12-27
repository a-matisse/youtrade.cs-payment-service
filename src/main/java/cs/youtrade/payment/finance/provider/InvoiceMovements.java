package cs.youtrade.payment.finance.provider;

import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.util.trybit.dto.TrybitInvoice;
import cs.youtrade.payment.api.finance.FinanceDirection;
import cs.youtrade.payment.api.finance.FinanceKind;
import cs.youtrade.payment.finance.FinanceWindow;
import cs.youtrade.payment.finance.dto.*;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.util.gson.JsonFields;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.Instant;

import static cs.youtrade.payment.finance.dto.MovementStatus.*;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class InvoiceMovements {
    public static SourcePage read(FinanceProvider invoices, Capability source, FinanceWindow window, String cursor) {
        var raw = invoices.fetch(source.project(), window.from(), window.to(), cursor, Instant.now());
        var items = raw.invoices().stream().filter(row -> !row.test())
                .map(row -> map(invoices, source, row)).toList();
        return new SourcePage(items, raw.nextCursor());
    }

    private static Movement map(FinanceProvider invoices, Capability source, FinanceInvoice row) {
        var data = row.details();
        var id = data.providerInvoiceId();
        var movement = FinanceIdentity.movement(source.project(), invoices.type(), source.accountId(), id);
        String raw = data.providerStatus();
        if (invoices.type() == TopUpType.HELEKET && raw != null && raw.startsWith("refund_")) {
            var refund = switch (raw) {
                case "refund_process" -> PENDING;
                case "refund_fail" -> FAILED;
                case "refund_paid" -> SUCCEEDED;
                default -> UNKNOWN;
            };
            return Movement.from(source, id, FinanceKind.REFUND, FinanceDirection.OUT).orderId(row.invoiceId())
                    .createdAt(row.createdAt()).status(refund).providerStatus(raw)
                    .limitation("INVOICE_REFUND_DEBIT_UNKNOWN").build();
        }
        var status = data.movementId() == null ? unconfirmed(invoices.type(), raw) : SUCCEEDED;
        var limitation = status == UNKNOWN ? "UNCONFIRMED_CREDIT" : null;
        var actual = status == SUCCEEDED ? data.merchantAmount() : null;
        return Movement.from(source, id, FinanceKind.CREDIT, FinanceDirection.IN)
                .movementId(movement).orderId(row.invoiceId()).status(status).providerStatus(data.providerStatus())
                .createdAt(row.createdAt()).occurredAt(JsonFields.instant(data.occurredAt()))
                .original(row.nominal()).customer(data.customerAmount()).actual(actual).fees(data.fees())
                .conversion(data.conversion()).network(data.network()).transactionIds(data.transactionIds())
                .limitation(limitation).build();
    }

    private static MovementStatus unconfirmed(TopUpType provider, String raw) {
        if (provider == TopUpType.TRYBIT) {
            return switch (TrybitInvoice.paymentStatus(raw)) {
                case PENDING -> MovementStatus.PENDING;
                case CANCELLED -> "failed".equals(raw) ? FAILED : CANCELLED;
                case COMPLETED -> UNKNOWN;
                case null -> UNKNOWN;
            };
        }
        return switch (String.valueOf(raw)) {
            case "cancel" -> CANCELLED;
            case "fail", "system_fail" -> FAILED;
            case "check", "process", "confirm_check", "wrong_amount_waiting" -> PENDING;
            default -> UNKNOWN;
        };
    }
}
