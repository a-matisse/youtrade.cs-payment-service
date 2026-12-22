package cs.youtrade.payment.api.finance;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentFinance(
        int schemaVersion, FinanceMoney expectedMerchantAmount, String observedAt, String providerInvoiceId, String providerAccountId,
        String sourceRef, String providerStatus, Boolean isFinal, String providerCreatedAt,
        String expiresAt, String occurredAt, String network, List<String> transactionIds,
        FinanceMoney customerAmount, FinanceMoney merchantAmount,
        @JsonInclude(JsonInclude.Include.ALWAYS) List<FinanceMoney> fees,
        FinanceConversion conversion, String movementId, FinanceKind kind, FinanceDirection direction
) {
}
