package cs.youtrade.payment.service.platega;

import com.ibm.icu.text.IDNA;
import com.ibm.icu.text.Normalizer2;
import cs.youtrade.payment.api.event.UserPaymentProcedureDto;
import cs.youtrade.payment.api.finance.FinanceMoney;
import cs.youtrade.payment.api.finance.PaymentFinance;
import cs.youtrade.payment.api.PaymentMethod;
import cs.youtrade.payment.api.PaymentStatus;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.util.finance.CalculationVersion;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.util.finance.MoneyMath;
import cs.youtrade.payment.util.gson.JsonFields;
import cs.youtrade.payment.util.platega.dto.PlategaInvoiceContext;
import cs.youtrade.payment.util.platega.PlategaCommunicationEndpoint;
import cs.youtrade.payment.util.platega.PlategaPayload;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.regex.Pattern;
import java.util.UUID;

@RequiredArgsConstructor
@Service
public class PlategaPaymentService {
    private static final String EMAIL_ATOM = "[\\p{L}\\p{M}\\p{N}!#$%&'*+/=?^_`{|}~-]+";
    private static final Pattern EMAIL_LOCAL_PART = Pattern.compile(EMAIL_ATOM + "(?:\\." + EMAIL_ATOM + ")*");
    private static final IDNA DOMAIN_IDNA = IDNA.getUTS46Instance(IDNA.DEFAULT | IDNA.USE_STD3_RULES
            | IDNA.CHECK_BIDI | IDNA.CHECK_CONTEXTJ | IDNA.CHECK_CONTEXTO);
    private static final Normalizer2 DOMAIN_NORMALIZER = Normalizer2.getInstance(null, "uts46", Normalizer2.Mode.COMPOSE);
    private static final String MONGOLIAN_TODO_SOFT_HYPHEN = "\u1806";
    private static final int EMAIL_MAX_LENGTH = 254;
    private static final int EMAIL_LOCAL_MAX_BYTES = 64;
    private static final String RUB = "RUB";
    private static final String USD_VALUATION_SOURCE = "PLATEGA.RUB_USDT_PARITY";

    private final PaymentProjects projects;
    private final PlategaRates rates;
    private final PlategaCommunicationEndpoint endpoint;
    private final PlategaEventPublisher publisher;

    public PlategaPayment create(String project, String orderId, BigDecimal amountRub, PaymentMethod method,
                                 String buyerEmail, String buyerId) {
        var normalizedAmount = normalizeRubAmount(amountRub);
        if (!validText(orderId, 256) || normalizedAmount == null
                || !validBuyerEmail(buyerEmail)
                || (buyerId != null && !validText(buyerId, 256))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Platega order, amount or buyer");
        }
        var credentials = projects.platega(project);
        if (!credentials.paymentConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Platega checkout return URLs are not configured");
        }
        var quote = rates.quote(project, method);
        var context = new PlategaInvoiceContext(project, orderId, method, normalizedAmount, quote.rate(),
                quote.updatedAt(), CalculationVersion.V2);
        var usd = valuation(context, HttpStatus.SERVICE_UNAVAILABLE);
        String payload = encodePayload(context);
        var invoice = endpoint.create(credentials, method, normalizedAmount, orderId, buyerEmail, buyerId, payload);
        publisher.register(project, invoice.transactionId(), payload);
        return new PlategaPayment(usd, normalizedAmount, quote, invoice.checkoutUrl());
    }

    public void processNotification(String project, UUID verifiedMerchantId,
                                    PlategaCallback notification, Instant observedAt) {
        if (notification == null || notification.id() == null || notification.status() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Platega callback");
        }
        var status = paymentStatus(notification.status());
        if (status == null || !notification.directInvoice()) {
            return;
        }
        if (!PlategaPayload.matches(notification.payload())) {
            publisher.rejectUnexpectedPayloadForIssuedInvoice(project, notification.id());
            return;
        }

        var context = PlategaPayload.decode(notification.payload());
        validateContext(project, context, notification);
        var account = FinanceIdentity.account(TopUpType.PLATEGA, verifiedMerchantId.toString());
        var event = paymentEvent(context, notification, status, account, observedAt.toString());
        publisher.publish(notification.id(), notification.payload(), event);
    }

    private static BigDecimal valuation(PlategaInvoiceContext context, HttpStatus error) {
        try {
            var usd = context.accountAmountUsd();
            if (usd.signum() > 0) return usd;
        } catch (ArithmeticException ex) {
            throw new ResponseStatusException(error, "Platega valuation overflow");
        }
        throw new ResponseStatusException(error, "Zero Platega valuation");
    }

    private static String encodePayload(PlategaInvoiceContext context) {
        try {
            return PlategaPayload.encode(context);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Platega invoice context");
        }
    }

    private static void validateContext(String project, PlategaInvoiceContext context, PlategaCallback notification) {
        if (context == null || !project.equals(context.project()) || !validText(context.orderId(), 256)
                || context.method() == null || notification.paymentMethod() == null
                || notification.paymentMethod().compareTo(BigDecimal.valueOf(PlategaCommunicationEndpoint.methodCode(context.method()))) != 0
                || !RUB.equals(notification.currency()) || normalizeRubAmount(notification.amount()) == null
                || normalizeRubAmount(context.amountRub()) == null || context.amountRub().compareTo(notification.amount()) != 0
                || context.rubToUsdt() == null || context.rubToUsdt().signum() <= 0
                || context.rubToUsdt().precision() > 48 || Math.abs((long) context.rubToUsdt().scale()) > 48
                || JsonFields.instant(context.quotedAt()) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Platega callback does not match the invoice");
        }
    }

    private static UserPaymentProcedureDto paymentEvent(PlategaInvoiceContext context, PlategaCallback notification,
                                                        PaymentStatus status, String account, String observedAt) {
        var providerId = notification.id().toString();
        var usd = valuation(context, HttpStatus.BAD_REQUEST);
        var paid = status == PaymentStatus.COMPLETED;
        var customer = paid ? FinanceMoney.fromAmounts(notification.amount(), notification.currency(), usd, USD_VALUATION_SOURCE) : null;
        var finance = new PaymentFinance(1, null, observedAt, providerId, account, "PLATEGA:transaction:" + providerId,
                notification.status(), null, null, null, null, null, null, customer, null,
                null, null, null, null, null);
        return UserPaymentProcedureDto.builder().project(context.project()).id(context.orderId())
                .type(TopUpType.PLATEGA).status(status).amount(usd)
                .paidAt(paid ? observedAt : null).finance(finance).build();
    }

    private static PaymentStatus paymentStatus(String status) {
        return switch (status) {
            case "CONFIRMED" -> PaymentStatus.COMPLETED;
            case "CANCELED" -> PaymentStatus.CANCELLED;
            default -> null;
        };
    }

    private static BigDecimal normalizeRubAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || (long) amount.precision() - amount.scale() > 18) {
            return null;
        }
        var normalized = MoneyMath.compact(amount);
        if (normalized.scale() > 2) {
            return null;
        }
        return normalized;
    }

    private static boolean validText(String value, int maxLength) {
        return value != null && !value.isBlank() && value.length() <= maxLength
                && value.chars().noneMatch(Character::isISOControl);
    }

    private static boolean validBuyerEmail(String email) {
        if (!validText(email, EMAIL_MAX_LENGTH)) {
            return false;
        }
        int separator = email.indexOf('@');
        if (separator <= 0) {
            return false;
        }
        var localPart = email.substring(0, separator);
        int localBytes = localPart.getBytes(StandardCharsets.UTF_8).length;
        if (localBytes > EMAIL_LOCAL_MAX_BYTES || !EMAIL_LOCAL_PART.matcher(localPart).matches()) {
            return false;
        }
        var rawDomain = email.substring(separator + 1);
        // The original address goes to Platega, so reject characters UTS #46 would remove.
        if (rawDomain.codePoints().anyMatch(codePoint -> "".equals(DOMAIN_NORMALIZER.getDecomposition(codePoint)))) {
            return false;
        }
        var domainInfo = new IDNA.Info();
        var domain = DOMAIN_IDNA.nameToASCII(rawDomain, new StringBuilder(), domainInfo);
        if (domainInfo.hasErrors() || domain.indexOf(".") <= 0 || domain.charAt(domain.length() - 1) == '.'
                || localBytes + 1 + domain.length() > EMAIL_MAX_LENGTH) {
            return false;
        }
        var unicodeDomain = DOMAIN_IDNA.nameToUnicode(domain, new StringBuilder(), domainInfo);
        return !domainInfo.hasErrors() && unicodeDomain.indexOf(MONGOLIAN_TODO_SOFT_HYPHEN) < 0;
    }
}
