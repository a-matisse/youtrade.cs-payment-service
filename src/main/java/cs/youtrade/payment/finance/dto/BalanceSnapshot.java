package cs.youtrade.payment.finance.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import java.util.List;

public record BalanceSnapshot(Capability source, Availability status, @JsonFormat(shape = JsonFormat.Shape.STRING) Instant observedAt,
                              Long retryAfterSeconds, List<WalletBalance> balances) {
}
