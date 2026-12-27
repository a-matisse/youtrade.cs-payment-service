package cs.youtrade.payment.finance.provider;

import cs.youtrade.payment.finance.FinanceWindow;
import cs.youtrade.payment.finance.dto.Capability;
import cs.youtrade.payment.finance.dto.StreamType;
import cs.youtrade.payment.finance.dto.WalletBalance;

import java.util.List;

public interface FinancialSource {
    String code();

    Capability capability(String project);

    List<WalletBalance> balances(Capability source);

    default SourcePage read(Capability source, StreamType stream, FinanceWindow window, String cursor) {
        throw new UnsupportedOperationException();
    }
}
