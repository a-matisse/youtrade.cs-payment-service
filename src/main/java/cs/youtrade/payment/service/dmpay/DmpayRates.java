package cs.youtrade.payment.service.dmpay;

import cs.youtrade.payment.api.PaymentMethod;
import cs.youtrade.payment.api.PaymentRate;
import cs.youtrade.payment.api.PaymentRateSource;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.util.dmpay.DmpayEndpoint;
import cs.youtrade.payment.util.dmpay.dto.DmpayTerms;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DmpayRates {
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
        return new PaymentRate("RUB", "USDT", BigDecimal.ONE.divide(rate, 18, RoundingMode.HALF_UP),
                PaymentRateSource.PROVIDER, date);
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
        if (!cached.available() || !positive(cached.rate()) || !positive(cached.minimum())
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
