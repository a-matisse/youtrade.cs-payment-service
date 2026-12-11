package cs.youtrade.payment.finance;

import cs.youtrade.payment.api.TopUpType;

public record FinanceCursor(
        int version, String scope, TopUpType provider, String sourceCursor, int skip, String pageFingerprint
) {
    private static final int VERSION = 1;

    public static FinanceCursor position(String scope, TopUpType provider, String sourceCursor) {
        return new FinanceCursor(VERSION, scope, provider, sourceCursor, 0, null);
    }

    public FinanceCursor withinPage(int next, String fingerprint) {
        return new FinanceCursor(version, scope, provider, sourceCursor, next, fingerprint);
    }

    public boolean validFor(String expectedScope) {
        return version == VERSION && expectedScope.equals(scope) && skip >= 0
                && ((skip == 0 && pageFingerprint == null) || (skip > 0 && pageFingerprint != null))
                && (provider != null || (sourceCursor == null && skip == 0));
    }
}
