package cs.youtrade.payment.finance;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

@ConfigurationProperties("youtrade.payment.finance")
public record FinanceProperties(Map<String, String> tokens, String cursorSecret) {
    public FinanceProperties {
        if (tokens == null) {
            tokens = Map.of();
        }
        tokens = Map.copyOf(tokens);
    }

    @Override
    public String toString() {
        return "FinanceProperties[redacted]";
    }
}
