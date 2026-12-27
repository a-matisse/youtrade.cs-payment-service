package cs.youtrade.payment.finance.provider;

import cs.youtrade.payment.finance.dto.Movement;

import java.util.List;

public record SourcePage(List<Movement> items, String nextCursor) {
    public SourcePage {
        if (items.size() > ProviderPage.MAX_ROWS) throw new IllegalArgumentException("Oversized page");
    }
}
