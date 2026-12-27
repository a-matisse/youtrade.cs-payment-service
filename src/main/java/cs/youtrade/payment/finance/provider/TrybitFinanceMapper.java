package cs.youtrade.payment.finance.provider;

import com.google.gson.JsonObject;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.util.finance.MoneyMath;
import cs.youtrade.payment.api.finance.FinanceDirection;
import cs.youtrade.payment.finance.dto.FinanceInvoice;
import cs.youtrade.payment.api.finance.FinanceKind;
import cs.youtrade.payment.api.finance.FinanceMoney;
import cs.youtrade.payment.api.finance.PaymentFinance;
import cs.youtrade.payment.util.trybit.dto.TrybitInvoice;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static cs.youtrade.payment.finance.provider.FinanceFields.*;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TrybitFinanceMapper {
    public static boolean supportsEvent(TrybitInvoice invoice) {
        var data = invoice.details();
        if (Boolean.TRUE.equals(bool(data, "test_mode"))) return true;
        if (!supportedAmounts(data, "amount_paid", "amount_paid_usd")) return false;
        if (!("paid".equals(invoice.status()) || "overpaid".equals(invoice.status()))) return true;
        return supportedAmounts(data, "received", "received_usd")
                && (!"merchant".equals(text(data, "side_commission")) || supportedAmounts(data, "fee", "fee_usd"))
                && (!"merchant".equals(text(data, "side_commission_cc"))
                    || supportedAmounts(data, "service_fee", "service_fee_usd"));
    }

    public static FinanceInvoice map(String project, String account, TrybitInvoice invoice, Instant observedAt) {
        var data = invoice.details();
        var currencyData = object(data, "currency");
        String currency = text(currencyData, "code");
        boolean testInvoice = Boolean.TRUE.equals(bool(data, "test_mode"));
        var receivedUsd = testInvoice ? null : positive(data, "amount_paid_usd");
        FinanceMoney customer = null;
        if (!testInvoice) {
            customer = customer(positive(data, "amount_paid"), currency, receivedUsd, "TRYBIT.amount_paid_usd");
        }
        String orderId = invoice.orderId();
        String providerId = invoice.uuid();
        String status = invoice.status();
        boolean paid = "paid".equals(status) || "overpaid".equals(status);
        var createdAt = trybitTime(text(data, "created"));
        var expiresAt = trybitTime(text(data, "expiry_date"));
        FinanceMoney merchant = null;
        Instant occurredAt = null;
        List<FinanceMoney> fees = null;
        if (paid) {
            occurredAt = trybitTime(invoice.dateFinished());
            if (!testInvoice) {
                merchant = money(positive(data, "received"), currency, positive(data, "received_usd"), "TRYBIT.received_usd");
                fees = fees(data, currency);
            }
        }
        String sourceRef = null;
        if (providerId != null && !providerId.isBlank()) {
            sourceRef = "TRYBIT:invoice:" + providerId;
        }
        String movement = null;
        FinanceKind kind = null;
        FinanceDirection direction = null;
        if (merchant != null && validOrder(orderId) && sourceRef != null && account != null) {
            movement = FinanceIdentity.movement(project, TopUpType.TRYBIT, account, providerId);
            kind = FinanceKind.CREDIT;
            direction = FinanceDirection.IN;
        }
        var details = new PaymentFinance(1, null, observedAt.toString(), providerId, account, sourceRef, status, null,
                iso(createdAt), iso(expiresAt), iso(occurredAt), text(object(currencyData, "network"), "code"),
                transactionIds(data, "tx_list"), customer, merchant, fees, null, movement, kind, direction);
        var valuation = MoneyMath.fits(invoice.amountUsd()) ? invoice.amountUsd() : null;
        var nominal = money(positive(data, "amount_in_fiat"), text(data, "fiat_currency"), valuation, "TRYBIT.amount_usd");
        return new FinanceInvoice(orderId, createdAt, receivedUsd, details, nominal, testInvoice);
    }

    private static boolean validOrder(String id) {
        return id != null && !id.isBlank() && !"None".equalsIgnoreCase(id.strip()) && !"null".equalsIgnoreCase(id.strip());
    }

    private static List<FinanceMoney> fees(JsonObject data, String currency) {
        var fees = new ArrayList<FinanceMoney>();
        if (!addFee(fees, data, currency, "side_commission", "fee")
                || !addFee(fees, data, currency, "side_commission_cc", "service_fee")) {
            return null;
        }
        return List.copyOf(fees);
    }

    private static boolean addFee(List<FinanceMoney> fees, JsonObject data, String currency, String side, String field) {
        String payer = text(data, side);
        if ("client".equals(payer)) {
            return true;
        }
        if (!"merchant".equals(payer)) {
            return false;
        }
        var amount = decimal(data, field);
        if (amount == null || amount.signum() < 0) {
            return false;
        }
        if (amount.signum() == 0) {
            return true;
        }
        String usdField = field + "_usd";
        var fee = money(amount, currency, positive(data, usdField), "TRYBIT." + usdField);
        if (fee == null) {
            return false;
        }
        fees.add(fee);
        return true;
    }
}
