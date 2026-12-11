package cs.youtrade.payment.finance;

import com.google.gson.JsonParseException;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.finance.dto.FinanceMovement;
import cs.youtrade.payment.finance.dto.FinancePage;
import cs.youtrade.payment.finance.provider.FinanceProvider;
import cs.youtrade.payment.finance.provider.ProviderPage;
import cs.youtrade.payment.util.communication.util.YtRestClientException;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
public class FinanceHistory {
    private final List<FinanceProvider> providers;
    private final FinanceCursorCodec cursors;

    public FinanceHistory(List<FinanceProvider> providers, FinanceCursorCodec cursors) {
        this.providers = providers.stream().sorted(Comparator.comparing(FinanceProvider::type)).toList();
        this.cursors = cursors;
    }

    public FinancePage read(String project, FinanceWindow window, String token) {
        cursors.requireConfigured();
        var accounts = accounts(project);
        if (accounts.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No finance provider is configured");
        }
        String scope = scope(project, window, accounts);
        var cursor = FinanceCursor.position(scope, accounts.getFirst().provider().type(), null);
        if (token != null) {
            cursor = cursors.decode(token, scope);
        }
        Instant observedAt = Instant.now();
        if (cursor.provider() == null) {
            return page(List.of(), cursor, observedAt);
        }
        return readProvider(project, window, cursor, accounts, observedAt);
    }

    private List<FinanceAccount> accounts(String project) {
        var active = new ArrayList<FinanceAccount>();
        for (var provider : providers) {
            String account = provider.account(project);
            if (account != null) {
                active.add(new FinanceAccount(provider, account));
            }
        }
        return active;
    }

    private String scope(String project, FinanceWindow window, List<FinanceAccount> accounts) {
        var options = new ArrayList<>(List.of(project, window.from().toString(), window.to().toString(),
                Integer.toString(window.limit())));
        for (var account : accounts) {
            options.add(account.provider().type().name());
            options.add(account.id());
        }
        return FinanceIdentity.digest(options);
    }

    private FinancePage readProvider(String project, FinanceWindow window, FinanceCursor cursor,
                                     List<FinanceAccount> accounts, Instant observedAt) {
        int index = providerIndex(accounts, cursor.provider());
        var provider = accounts.get(index).provider();
        var upstream = fetch(provider, project, window, cursor.sourceCursor(), observedAt);
        var invoices = upstream.invoices();
        String fingerprint = FinanceIdentity.digest(invoices.stream()
                .map(invoice -> invoice.details().providerInvoiceId()).toList());
        if (cursor.skip() > 0 && (cursor.skip() >= invoices.size()
                || !Objects.equals(cursor.pageFingerprint(), fingerprint))) {
            throw FinanceCursorCodec.invalid();
        }
        var movements = new ArrayList<FinanceMovement>();
        int row = cursor.skip();
        while (row < invoices.size() && movements.size() < window.limit()) {
            var invoice = invoices.get(row++);
            if (invoice.details().movementId() != null && window.includes(invoice.createdAt())) {
                movements.add(new FinanceMovement(project, invoice.invoiceId(), provider.type(), invoice.details()));
            }
        }
        var next = nextCursor(cursor, accounts, index, upstream, row, fingerprint);
        return page(List.copyOf(movements), next, observedAt);
    }

    private int providerIndex(List<FinanceAccount> accounts, TopUpType type) {
        for (int index = 0; index < accounts.size(); index++) {
            if (accounts.get(index).provider().type() == type) {
                return index;
            }
        }
        throw FinanceCursorCodec.invalid();
    }

    private ProviderPage fetch(FinanceProvider provider, String project, FinanceWindow window,
                               String cursor, Instant observedAt) {
        try {
            return provider.fetch(project, window.from(), window.to(), cursor, observedAt);
        } catch (ResponseStatusException | JsonParseException | IllegalArgumentException | IllegalStateException
                 | YtRestClientException e) {
            log.warn("Finance history unavailable for project {} and provider {} ({})",
                    project, provider.type(), e.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Finance provider temporarily unavailable");
        }
    }

    private FinanceCursor nextCursor(FinanceCursor current, List<FinanceAccount> accounts, int index,
                                     ProviderPage upstream, int row, String fingerprint) {
        if (row < upstream.invoices().size()) {
            return current.withinPage(row, fingerprint);
        }
        if (upstream.nextCursor() != null) {
            return FinanceCursor.position(current.scope(), current.provider(), upstream.nextCursor());
        }
        TopUpType nextProvider = null;
        if (index + 1 < accounts.size()) {
            nextProvider = accounts.get(index + 1).provider().type();
        }
        return FinanceCursor.position(current.scope(), nextProvider, null);
    }

    private FinancePage page(List<FinanceMovement> movements, FinanceCursor cursor, Instant observedAt) {
        return new FinancePage(movements, cursors.encode(cursor), cursor.provider() != null, null, observedAt.toString());
    }
}
