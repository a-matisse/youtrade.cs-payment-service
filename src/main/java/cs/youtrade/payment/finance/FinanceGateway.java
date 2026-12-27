package cs.youtrade.payment.finance;

import cs.youtrade.payment.api.finance.FinanceDirection;
import cs.youtrade.payment.api.finance.FinanceKind;
import cs.youtrade.payment.finance.dto.*;
import cs.youtrade.payment.finance.provider.FinancialSource;
import cs.youtrade.payment.finance.provider.SourcePage;
import cs.youtrade.payment.util.communication.ReadFailure;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import jakarta.annotation.PreDestroy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static cs.youtrade.payment.finance.dto.Availability.*;

@Service
@EnableConfigurationProperties(FinanceWallets.class)
public class FinanceGateway {
    private final Map<String, FinancialSource> sources = new TreeMap<>();
    private final Map<String, Long> retryAt = new ConcurrentHashMap<>();
    private final FinanceCursorCodec codec;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public FinanceGateway(List<FinancialSource> adapters, FinanceCursorCodec codec) {
        this.codec = codec;
        for (var adapter : adapters) {
            if (sources.put(adapter.code(), adapter) != null) throw new IllegalArgumentException("Duplicate source");
        }
    }

    public List<Capability> capabilities(String project) {
        return sources.values().stream().map(source -> source.capability(project)).toList();
    }

    public List<BalanceSnapshot> balances(String project, String provider) {
        var selected = provider == null ? capabilities(project) : List.of(source(provider).capability(project));
        var pending = selected.stream().map(account -> CompletableFuture
                .supplyAsync(() -> balance(account), executor)
                .completeOnTimeout(unavailable(account, TEMPORARILY_UNAVAILABLE, null), 25, TimeUnit.SECONDS)).toList();
        return pending.stream().map(CompletableFuture::join).toList();
    }

    private BalanceSnapshot balance(Capability account) {
        if (account.balance() != AVAILABLE) return unavailable(account, account.balance(), null);
        try {
            var rows = fetch(account, () -> source(account.provider()).balances(account));
            return new BalanceSnapshot(account, AVAILABLE, Instant.now(), null, rows);
        } catch (ReadFailure failure) {
            var state = failure.getUpstreamStatus() == 403 || failure.getUpstreamStatus() == 401 ? RESTRICTED : TEMPORARILY_UNAVAILABLE;
            return unavailable(account, state, failure.getDelay());
        }
    }

    private BalanceSnapshot unavailable(Capability account, Availability status, Long delay) {
        return new BalanceSnapshot(account, status, null, delay, List.of());
    }

    private FinancialSource source(String provider) {
        if (provider == null || !sources.containsKey(provider)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid provider");
        }
        return sources.get(provider);
    }

    private <T> T fetch(Capability account, Supplier<T> request) {
        String key = account.project() + "/" + account.provider();
        long remaining = retryAt.getOrDefault(key, 0L) - Instant.now().getEpochSecond();
        if (remaining > 0) throw new ReadFailure(429, remaining);
        try {
            return request.get();
        } catch (ReadFailure e) {
            if (e.getUpstreamStatus() == 429) retryAt.merge(key, Instant.now().getEpochSecond() + e.getDelay(), Math::max);
            throw e;
        } catch (RuntimeException e) {
            throw new ReadFailure(503, 30);
        }
    }

    public MovementPage history(String project, String provider, String accountId, FinanceWindow window,
                                FinanceDirection direction, FinanceKind kind, String token) {
        var adapter = source(provider);
        var account = adapter.capability(project);
        if (accountId != null && !accountId.equals(account.accountId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid account");
        }
        var availability = kind == FinanceKind.WITHDRAWAL ? account.withdrawals() : account.history();
        if (availability != AVAILABLE) {
            if (token != null) throw FinanceCursorCodec.invalid();
            return page(account, availability, window, null, List.of(), null);
        }
        codec.requireConfigured();
        var streams = account.streams().stream().filter(stream -> supports(account, stream, kind)).toList();
        if (streams.isEmpty()) {
            if (token != null) throw FinanceCursorCodec.invalid();
            return page(account, UNVERIFIED, window, null, List.of(), null);
        }
        String scope = FinanceIdentity.digest(List.of("v2", project, provider, account.accountId(), account.attribution(),
                window.toString(), String.valueOf(direction), String.valueOf(kind), account.streams().toString()));
        var cursor = token == null ? FinanceV2Cursor.start(scope, 0, null) : codec.decodeSigned(token, FinanceV2Cursor.class);
        if (cursor.version() != 2 || !scope.equals(cursor.scope()) || cursor.stream() < 0
                || cursor.stream() >= streams.size() || cursor.skip() < 0) throw FinanceCursorCodec.invalid();

        var stream = streams.get(cursor.stream());
        var raw = fetch(account, () -> adapter.read(account, stream, window, cursor.upstream()));
        String fingerprint = FinanceIdentity.digest(raw.items().stream().map(Movement::movementId).toList());
        int row = cursor.skip();
        if (row > 0 && (row >= raw.items().size() || !fingerprint.equals(cursor.fingerprint()))) {
            throw FinanceCursorCodec.invalid();
        }
        var items = new ArrayList<Movement>();
        while (row < raw.items().size() && items.size() < window.limit()) {
            var item = raw.items().get(row++);
            if (window.includes(item.createdAt()) && (direction == null || direction == item.direction())
                    && (kind == null || kind == item.kind())) items.add(item);
        }
        String next = next(cursor, raw, row, fingerprint, streams.size());
        return page(account, AVAILABLE, window, stream, items, next);
    }

    private boolean supports(Capability account, StreamType stream, FinanceKind kind) {
        if (kind == null) return true;
        return switch (stream) {
            case INVOICES -> kind == FinanceKind.CREDIT || kind == FinanceKind.REFUND && "HELEKET".equals(account.provider());
            case PAYMENTS -> kind == FinanceKind.CREDIT;
            case PAYOUTS -> kind == FinanceKind.WITHDRAWAL;
            case TRANSACTIONS -> kind == FinanceKind.PURCHASE || kind == FinanceKind.DEPOSIT
                    || kind == FinanceKind.ADJUSTMENT || kind == FinanceKind.OTHER;
            case STARS -> kind != FinanceKind.CONVERSION && kind != FinanceKind.ADJUSTMENT && kind != FinanceKind.DEPOSIT;
        };
    }

    private MovementPage page(Capability source, Availability status, FinanceWindow window, StreamType stream,
                              List<Movement> items, String next) {
        var observed = stream == null ? null : Instant.now();
        return new MovementPage(source, status, window, "CREATED_AT_UTC_INCLUSIVE", "DEPTH_UNKNOWN",
                stream, observed, items, next != null, next);
    }

    private String next(FinanceV2Cursor cursor, SourcePage page, int row, String fingerprint, int count) {
        if (row < page.items().size()) {
            return codec.encode(new FinanceV2Cursor(2, cursor.scope(), cursor.stream(), cursor.upstream(), row, fingerprint));
        }
        if (page.nextCursor() != null) {
            return codec.encode(FinanceV2Cursor.start(cursor.scope(), cursor.stream(), page.nextCursor()));
        }
        if (cursor.stream() + 1 == count) return null;
        return codec.encode(FinanceV2Cursor.start(cursor.scope(), cursor.stream() + 1, null));
    }

    @PreDestroy
    public void close() {
        executor.shutdownNow();
    }
}
