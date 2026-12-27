package cs.youtrade.payment.finance.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import cs.youtrade.payment.api.finance.FinanceConversion;
import cs.youtrade.payment.api.finance.FinanceDirection;
import cs.youtrade.payment.api.finance.FinanceKind;
import cs.youtrade.payment.api.finance.FinanceMoney;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.util.finance.MoneyMath;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

@Builder
public record Movement(String movementId, String sourceId, String project, String provider, String accountId,
                       String attribution, FinanceKind kind, FinanceDirection direction, MovementStatus status,
                       String providerStatus, @JsonFormat(shape = JsonFormat.Shape.STRING) Instant createdAt,
                       @JsonFormat(shape = JsonFormat.Shape.STRING) Instant occurredAt, String orderId,
                       FinanceMoney original, FinanceMoney customer, FinanceMoney expected, FinanceMoney actual,
                       FinanceMoney recipient, List<FinanceMoney> fees, FinanceConversion conversion,
                       String network, List<String> transactionIds, String limitation) {
    public Movement {
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(status);
        Objects.requireNonNull(direction);
        boolean refundedDebit = "TELEGRAM".equals(provider) && kind == FinanceKind.WITHDRAWAL
                && direction == FinanceDirection.OUT && status == MovementStatus.FAILED;
        if (sourceId == null || sourceId.isBlank() || sourceId.length() > 256
                || actual != null && (!refundedDebit && status != MovementStatus.SUCCEEDED || direction == FinanceDirection.UNKNOWN)) {
            throw new IllegalArgumentException("Invalid movement");
        }
        if (movementId == null) {
            movementId = "movement-" + FinanceIdentity.digest(List.of(project, provider, accountId, sourceId, kind.name()));
        }
        validate(original);
        validate(customer);
        validate(expected);
        validate(actual);
        validate(recipient);
        if (fees != null) fees.forEach(Movement::validate);
        if (conversion != null) MoneyMath.exact(new BigDecimal(conversion.rate()));
    }

    public static MovementBuilder from(Capability source, String sourceId, FinanceKind kind, FinanceDirection direction) {
        return builder().project(source.project()).provider(source.provider()).accountId(source.accountId())
                .attribution(source.attribution()).sourceId(sourceId).kind(kind).direction(direction);
    }

    private static void validate(FinanceMoney money) {
        if (money == null) return;
        if (MoneyMath.exact(new BigDecimal(money.amount())).signum() < 0) {
            throw new IllegalArgumentException("Negative magnitude");
        }
        if (money.amountUsd() != null) MoneyMath.exact(new BigDecimal(money.amountUsd()));
    }
}
