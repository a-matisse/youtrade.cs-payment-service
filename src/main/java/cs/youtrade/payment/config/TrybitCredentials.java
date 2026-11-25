package cs.youtrade.payment.config;

public record TrybitCredentials(String shopId, String apiKey, String secretKey) {
    public boolean configured() {
        return shopId != null && !shopId.isBlank()
                && apiKey != null && !apiKey.isBlank()
                && secretKey != null && !secretKey.isBlank();
    }

    @Override
    public String toString() {
        return "TrybitCredentials[redacted]";
    }
}
