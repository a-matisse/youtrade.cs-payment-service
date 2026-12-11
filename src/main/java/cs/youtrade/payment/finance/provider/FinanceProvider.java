package cs.youtrade.payment.finance.provider;

import cs.youtrade.payment.api.TopUpType;

import java.time.Instant;
import java.time.LocalDate;

public interface FinanceProvider {
    TopUpType type();

    String account(String project);

    ProviderPage fetch(String project, LocalDate from, LocalDate to, String cursor, Instant observedAt);
}
