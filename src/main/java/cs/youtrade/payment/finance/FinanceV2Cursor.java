package cs.youtrade.payment.finance;

public record FinanceV2Cursor(int version, String scope, int stream, String upstream, int skip, String fingerprint) {
    public static FinanceV2Cursor start(String scope, int stream, String upstream) {
        return new FinanceV2Cursor(2, scope, stream, upstream, 0, null);
    }
}
