package cs.youtrade.payment.finance;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

@ConfigurationProperties("youtrade.payment.finance.wallets")
public record FinanceWallets(Map<String, String> heleket, Map<String, String> payouts, Map<String, String> trybit,
                             Map<String, String> platega, String dmpayOwner, String dmpayKey,
                             String starsBot,
                             String starsUrl, String starsToken) {
    public static boolean dedicated(Map<String, String> bindings, String project, String id) {
        return bindings != null && id != null && !id.isBlank() && id.equals(bindings.get(project))
                && bindings.values().stream().filter(id::equalsIgnoreCase).count() == 1;
    }

    public boolean independentDmpayKey(String paymentKey) {
        return dmpayKey != null && !dmpayKey.isBlank() && dmpayKey.equals(dmpayKey.strip())
                && !dmpayKey.equals(paymentKey.strip());
    }

    public String payoutKey(String project) {
        if (payouts == null) return null;
        var key = payouts.get(project);
        return dedicated(payouts, project, key) ? key : null;
    }

    @Override
    public String toString() {
        return "FinanceWallets[redacted]";
    }
}
