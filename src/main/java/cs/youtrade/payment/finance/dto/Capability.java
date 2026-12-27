package cs.youtrade.payment.finance.dto;

import java.util.List;

import static cs.youtrade.payment.finance.dto.Availability.*;

public record Capability(String project, String provider, String accountId, String attribution,
                         Availability balance, Availability history, Availability withdrawals,
                         List<StreamType> streams, List<String> limitations) {
    public static Capability unavailable(String project, String provider, Availability reason) {
        return new Capability(project, provider, null, "NONE", reason, reason, reason, List.of(), List.of());
    }

    public static Capability merchant(String project, String provider, String account, boolean isolated,
                                      Availability payouts, String limitation) {
        if (account == null) return unavailable(project, provider, NOT_CONFIGURED);
        var streams = payouts == AVAILABLE ? List.of(StreamType.INVOICES, StreamType.PAYOUTS) : List.of(StreamType.INVOICES);
        var balance = isolated ? AVAILABLE : RESTRICTED;
        String attribution = isolated ? "DEDICATED_MERCHANT" : "MERCHANT_INVOICES_ONLY";
        return new Capability(project, provider, account, attribution, balance, AVAILABLE, payouts, streams,
                List.of(limitation, "MANUAL_AND_AUTOMATIC_COVERAGE_UNKNOWN"));
    }
}
