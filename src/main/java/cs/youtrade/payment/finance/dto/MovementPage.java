package cs.youtrade.payment.finance.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import cs.youtrade.payment.finance.FinanceWindow;

import java.time.Instant;
import java.util.List;

public record MovementPage(Capability source, Availability status, FinanceWindow window, String timeBasis,
                           String coverage, StreamType stream, @JsonFormat(shape = JsonFormat.Shape.STRING) Instant observedAt, List<Movement> items,
                           boolean hasMore, String nextCursor) {
}
