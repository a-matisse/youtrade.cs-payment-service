package cs.youtrade.payment.service.dmpay;

import cs.youtrade.payment.api.PaymentRate;
import cs.youtrade.payment.api.PaymentRateSource;
import cs.youtrade.payment.util.dmpay.dto.DmpayInvoice;
import cs.youtrade.payment.util.finance.CalculationVersion;
import cs.youtrade.payment.util.gson.JsonFields;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record DmpayBinding(UUID id, BigDecimal amount, BigDecimal fee, BigDecimal net, BigDecimal rate,
                            String created, String expires, CalculationVersion calculation) {
    private static final Set<String> STATUSES = Set.of("pending", "paid", "credited", "expired", "cancelled");

    public static DmpayBinding verify(DmpayInvoice invoice, String order) {
        if (invoice == null || !order.equals(invoice.orderId()) || invoice.status() == null
                || !STATUSES.contains(invoice.status()) || invoice.id() == null
                || !DmpayRates.positive(invoice.amount()) || !DmpayRates.positive(invoice.payout())
                || !DmpayRates.validRate(invoice.rate())
                || invoice.fee() == null || invoice.fee().signum() < 0 || invoice.fee().precision() > 32
                || Math.abs((long) invoice.fee().scale()) > 18
                || invoice.amount().subtract(invoice.fee()).compareTo(invoice.payout()) != 0) {
            throw new IllegalArgumentException("Invalid DMpay invoice");
        }
        var net = DmpayRates.verifiedNet(invoice.payout(), invoice.rate(), invoice.net());
        var id = UUID.fromString(invoice.id());
        Instant created = JsonFields.instant(invoice.createdAt());
        Instant expires = JsonFields.instant(invoice.expiresAt());
        if (!id.toString().equalsIgnoreCase(invoice.id()) || created == null || expires == null
                || !expires.isAfter(created)
                || (paid(invoice.status()) && JsonFields.instant(invoice.paidAt()) == null)) {
            throw new IllegalArgumentException("Invalid DMpay identity or timestamps");
        }
        return new DmpayBinding(id, invoice.amount().setScale(2), invoice.fee().setScale(2),
                net, invoice.rate().stripTrailingZeros(), created.toString(), expires.toString(), CalculationVersion.V2);
    }

    public static boolean paid(String status) {
        return "paid".equals(status) || "credited".equals(status);
    }

    public DmpayBinding legacy() {
        return new DmpayBinding(id, amount, fee, net, rate, created, expires, null);
    }

    public PaymentRate quote() {
        if (calculation == null) {
            var legacyRate = BigDecimal.ONE.divide(rate, 18, RoundingMode.HALF_UP);
            return new PaymentRate("RUB", "USDT", legacyRate, PaymentRateSource.PROVIDER, created);
        }
        return DmpayRates.quote(rate, created);
    }

    public BigDecimal usd() {
        if (calculation == null) return amount.divide(rate, 12, RoundingMode.HALF_UP);
        return DmpayRates.convert(amount, rate);
    }
}
