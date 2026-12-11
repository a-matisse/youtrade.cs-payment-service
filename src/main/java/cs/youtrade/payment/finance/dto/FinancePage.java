package cs.youtrade.payment.finance.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record FinancePage(List<FinanceMovement> items, String nextCursor, boolean hasMore,
                          @JsonInclude(JsonInclude.Include.ALWAYS) String coverageFrom, String observedAt) {
}
