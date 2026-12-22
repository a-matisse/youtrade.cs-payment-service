package cs.youtrade.payment.service.dmpay;

import cs.youtrade.payment.api.PaymentStatus;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.api.event.UserPaymentProcedureDto;
import cs.youtrade.payment.api.finance.FinanceConversion;
import cs.youtrade.payment.api.finance.FinanceDirection;
import cs.youtrade.payment.api.finance.FinanceKind;
import cs.youtrade.payment.api.finance.FinanceMoney;
import cs.youtrade.payment.api.finance.PaymentFinance;
import cs.youtrade.payment.util.dmpay.dto.DmpayInvoice;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class DmpayFinanceMapper {
    public static UserPaymentProcedureDto event(String project, String id, DmpayBinding binding, DmpayInvoice invoice) {
        boolean paid = DmpayBinding.paid(invoice.status());
        boolean credited = "credited".equals(invoice.status());
        String providerId = binding.id().toString();
        String account = FinanceIdentity.account(TopUpType.DMPAY, project);
        var net = FinanceMoney.fromAmounts(binding.net(), "USDT", binding.net(), "DMPAY.USDT_USD_PARITY");
        var customer = paid ? FinanceMoney.fromAmounts(binding.amount(), "RUB", binding.usd(),
                "DMPAY.RUB_USDT_PARITY") : null;
        var rate = DmpayRates.quote(binding.rate(), binding.created()).rate().toPlainString();
        String movement = credited ? FinanceIdentity.movement(project, TopUpType.DMPAY, account, providerId) : null;
        var status = paid ? PaymentStatus.COMPLETED : PaymentStatus.CANCELLED;
        var expected = paid && !credited ? net : null;
        var actual = credited ? net : null;
        var kind = credited ? FinanceKind.CREDIT : null;
        var direction = credited ? FinanceDirection.IN : null;
        var paidAt = paid ? invoice.paidAt() : null;
        var conversion = paid ? new FinanceConversion("RUB", "USDT", rate) : null;
        var fees = paid ? fees(binding.fee()) : null;
        var finance = new PaymentFinance(1, expected, Instant.now().toString(), providerId, account,
                "DMPAY:payment:" + providerId, invoice.status(), !"paid".equals(invoice.status()), binding.created(),
                binding.expires(), paidAt, null, null, customer, actual, fees, conversion, movement, kind, direction);
        return UserPaymentProcedureDto.builder().project(project).id(id).amount(binding.usd()).type(TopUpType.DMPAY)
                .status(status).paidAt(paidAt).finance(finance).build();
    }

    private static List<FinanceMoney> fees(BigDecimal fee) {
        if (fee.signum() == 0) return List.of();
        return List.of(FinanceMoney.fromAmounts(fee, "RUB", null, null));
    }
}
