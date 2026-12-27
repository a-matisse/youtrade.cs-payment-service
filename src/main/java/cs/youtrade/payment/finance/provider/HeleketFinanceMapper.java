package cs.youtrade.payment.finance.provider;

import com.google.gson.JsonObject;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.api.finance.FinanceConversion;
import cs.youtrade.payment.api.finance.FinanceDirection;
import cs.youtrade.payment.finance.dto.FinanceInvoice;
import cs.youtrade.payment.api.finance.FinanceKind;
import cs.youtrade.payment.api.finance.FinanceMoney;
import cs.youtrade.payment.api.finance.PaymentFinance;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

import static cs.youtrade.payment.finance.provider.FinanceFields.*;
import static cs.youtrade.payment.util.gson.JsonFields.instant;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class HeleketFinanceMapper {
    public static boolean supportsEvent(JsonObject payment) {
        if (!supportedAmounts(payment, "payment_amount", "payment_amount_usd")) return false;
        var conversion = object(payment, "convert");
        if (!supportedAmounts(conversion, "rate")) return false;
        String status = text(payment, "status");
        if (!("paid".equals(status) || "paid_over".equals(status))
                || Boolean.FALSE.equals(bool(payment, "is_final"))) return true;
        if (payment.has("convert") && !payment.get("convert").isJsonNull()) {
            return supportedAmounts(conversion, "amount");
        }
        return supportedAmounts(payment, "merchant_amount");
    }

    public static FinanceInvoice map(String project, String account, JsonObject payment, Instant observedAt) {
        String invoiceId = id(payment, "order_id");
        String providerId = id(payment, "uuid");
        String status = text(payment, "status");
        Boolean finalInvoice = bool(payment, "is_final");
        var createdAt = instant(text(payment, "created_at"));
        var receivedUsd = positive(payment, "payment_amount_usd");
        String payerCurrency = text(payment, "payer_currency");
        var customer = customer(positive(payment, "payment_amount"), payerCurrency, receivedUsd,
                "HELEKET.payment_amount_usd");
        boolean paid = ("paid".equals(status) || "paid_over".equals(status)) && !Boolean.FALSE.equals(finalInvoice);
        var conversionData = object(payment, "convert");
        FinanceMoney merchant = null;
        if (paid) {
            merchant = creditedAmount(payment, conversionData, payerCurrency);
        }
        String sourceRef = null;
        if (providerId != null) {
            sourceRef = "HELEKET:payment:" + providerId;
        }
        String movement = null;
        FinanceKind kind = null;
        FinanceDirection direction = null;
        if (merchant != null && invoiceId != null && providerId != null && account != null) {
            movement = FinanceIdentity.movement(project, TopUpType.HELEKET, account, providerId);
            kind = FinanceKind.CREDIT;
            direction = FinanceDirection.IN;
        }
        String txid = id(payment, "txid");
        List<String> transactionIds = null;
        if (txid != null) {
            transactionIds = List.of(txid);
        }
        var details = new PaymentFinance(1, null, observedAt.toString(), providerId, account, sourceRef, status, finalInvoice,
                iso(createdAt), epochSeconds(payment, "expired_at"), null, text(payment, "network"), transactionIds,
                customer, merchant, null, conversion(conversionData, payerCurrency), movement, kind, direction);
        var nominal = money(positive(payment, "amount"), text(payment, "currency"), null, null);
        return new FinanceInvoice(invoiceId, createdAt, receivedUsd, details, nominal, false);
    }

    private static FinanceMoney creditedAmount(JsonObject payment, JsonObject conversion, String payerCurrency) {
        if (payment.has("convert") && !payment.get("convert").isJsonNull()) {
            return money(positive(conversion, "amount"), text(conversion, "to_currency"), null, null);
        }
        return money(positive(payment, "merchant_amount"), payerCurrency, null, null);
    }

    private static FinanceConversion conversion(JsonObject conversion, String from) {
        String to = text(conversion, "to_currency");
        var rate = positive(conversion, "rate");
        if (!isCurrency(from) || !isCurrency(to) || rate == null) {
            return null;
        }
        return new FinanceConversion(from, to, plain(rate));
    }
}
