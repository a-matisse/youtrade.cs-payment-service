package cs.youtrade.payment.service.platega;

import cs.youtrade.payment.api.PaymentMethod;
import cs.youtrade.payment.api.PaymentRate;
import cs.youtrade.payment.api.PaymentRateSource;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.util.finance.MoneyMath;
import cs.youtrade.payment.util.platega.PlategaCommunicationEndpoint;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@RequiredArgsConstructor
@Service
public class PlategaRates {
    private static final String RUB = "RUB";
    private static final String USDT = "USDT";
    private static final String USD = "USD";

    private final PaymentProjects projects;
    private final PlategaCommunicationEndpoint endpoint;

    public PaymentRate quote(String project, PaymentMethod method) {
        var quote = endpoint.rate(projects.platega(project), method);
        if (!MoneyMath.fits(quote.rate())) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Unsupported Platega rate precision");
        }
        return quote;
    }

    public List<PaymentRate> list(String project, PaymentMethod method) {
        var quote = quote(project, method);
        return List.of(quote,
                new PaymentRate(RUB, USD, quote.rate(), PaymentRateSource.ACCOUNTING_PARITY, quote.updatedAt()),
                new PaymentRate(USDT, USD, BigDecimal.ONE, PaymentRateSource.ACCOUNTING_PARITY, null),
                identity(RUB), identity(USD), identity(USDT));
    }

    private static PaymentRate identity(String currency) {
        return new PaymentRate(currency, currency, BigDecimal.ONE, PaymentRateSource.IDENTITY, null);
    }
}
