package cs.youtrade.payment.config;

public record DmpayCredentials(boolean enabled, String apiKey, String webhookSecret) {
    public boolean configured() {
        return apiKey != null && !apiKey.isBlank() && webhookSecret != null && !webhookSecret.isBlank();
    }

    public boolean available() {
        return enabled && configured();
    }

    @Override
    public String toString() {
        return "DmpayCredentials[redacted]";
    }
}
