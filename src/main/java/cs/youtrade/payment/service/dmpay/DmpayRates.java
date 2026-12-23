package cs.youtrade.payment.service.dmpay;

import cs.youtrade.payment.api.PaymentMethod;
import cs.youtrade.payment.api.PaymentRate;
import cs.youtrade.payment.api.PaymentRateSource;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.util.dmpay.DmpayEndpoint;
import cs.youtrade.payment.util.dmpay.dto.DmpayTerms;
import cs.youtrade.payment.util.finance.MoneyMath;
import cs.youtrade.payment.util.finance.ProviderDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DmpayRates {
    private static final int MAX_SETTLEMENT_INPUT_DIGITS = 256;
    private final PaymentProjects projects;
    private final DmpayEndpoint endpoint;
    private DmpayTerms cached;
    private Instant expires = Instant.MIN;

    public List<PaymentRate> list(String project, PaymentMethod method) {
        if (method != PaymentMethod.SBP) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "DMpay supports SBP only");
        }
        var quote = quote(terms(project).rate(), null);
        return List.of(quote,
                new PaymentRate("RUB", "USD", quote.rate(), PaymentRateSource.ACCOUNTING_PARITY, null),
                new PaymentRate("USDT", "USD", BigDecimal.ONE, PaymentRateSource.ACCOUNTING_PARITY, null),
                identity("RUB"), identity("USD"), identity("USDT"));
    }

    private static PaymentRate identity(String currency) {
        return new PaymentRate(currency, currency, BigDecimal.ONE, PaymentRateSource.IDENTITY, null);
    }

    public static PaymentRate quote(BigDecimal rate, String date) {
        return new PaymentRate("RUB", "USDT", convert(BigDecimal.ONE, rate),
                PaymentRateSource.PROVIDER, date);
    }

    static BigDecimal convert(BigDecimal rub, BigDecimal rate) {
        return MoneyMath.store(MoneyMath.divide(rub, rate));
    }

    static boolean validRate(BigDecimal rate) {
        if (!ProviderDecimal.supported(rate) || rate.signum() <= 0 || !MoneyMath.fits(rate)
                || (long) rate.precision() - rate.scale() > 12) return false;
        return MoneyMath.canInvert(rate);
    }

    static BigDecimal verifiedNet(BigDecimal payout, BigDecimal rate, BigDecimal net) {
        if (net == null || net.signum() <= 0 || net.precision() > MAX_SETTLEMENT_INPUT_DIGITS) {
            throw new IllegalArgumentException("Invalid DMpay settlement amount");
        }
        var exact = MoneyMath.exact(net);
        var normalized = exact.stripTrailingZeros();
        // Keep the original Redis representation for invoices settled to whole cents.
        var stored = normalized.scale() < 2 ? normalized.setScale(2) : normalized;
        int settlementScale = stored.scale() == 2 ? 2 : Math.min(net.scale(), exact.scale());
        var unit = BigDecimal.ONE.scaleByPowerOfTen(-settlementScale);
        // A downward-rounded settlement must bracket the payout within one reported unit.
        if (MoneyMath.multiply(stored, rate).compareTo(payout) > 0
                || MoneyMath.multiply(stored.add(unit), rate).compareTo(payout) <= 0) {
            throw new IllegalArgumentException("Inconsistent DMpay settlement amount");
        }
        return stored;
    }

    // Only twister-pay can pass the project check.
    public synchronized DmpayTerms terms(String project) {
        var credentials = projects.dmpay(project);
        if (!credentials.available()) {
            throw unavailable();
        }
        if (!Instant.now().isBefore(expires)) {
            try {
                cached = endpoint.terms(credentials);
            } catch (ResponseStatusException ex) {
                throw unavailable();
            }
            expires = Instant.now().plusSeconds(30);
        }
        if (!cached.available() || !validRate(cached.rate()) || !positive(cached.minimum())
                || !positive(cached.maximum()) || cached.maximum().compareTo(cached.minimum()) < 0) {
            throw unavailable();
        }
        return cached;
    }

    public static boolean positive(BigDecimal value) {
        return value != null && value.signum() > 0 && value.precision() <= 32 && Math.abs((long) value.scale()) <= 18
                && value.precision() - value.scale() <= 12;
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "DMpay terms unavailable");
    }
}
