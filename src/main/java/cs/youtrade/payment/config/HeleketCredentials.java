package cs.youtrade.payment.config;

public record HeleketCredentials(String merchantId, String apiKey) {
    public boolean configured() {
        return merchantId != null && !merchantId.isBlank()
                && apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String toString() {
        return "HeleketCredentials[redacted]";
    }
}
