package cs.youtrade.payment.finance.provider;

import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import cs.youtrade.payment.api.finance.FinanceDirection;
import cs.youtrade.payment.api.finance.FinanceKind;
import cs.youtrade.payment.api.finance.FinanceMoney;
import cs.youtrade.payment.finance.FinanceWallets;
import cs.youtrade.payment.finance.FinanceWindow;
import cs.youtrade.payment.finance.dto.*;
import cs.youtrade.payment.util.communication.HttpMethod;
import cs.youtrade.payment.util.communication.ReadFailure;
import cs.youtrade.payment.util.communication.YtSyncRestClient;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.util.finance.MoneyMath;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static cs.youtrade.payment.config.PaymentProjectProperties.LIS_TM;
import static cs.youtrade.payment.finance.dto.Availability.*;
import static cs.youtrade.payment.finance.dto.MovementStatus.*;
import static cs.youtrade.payment.finance.provider.FinanceFields.*;
import static cs.youtrade.payment.util.gson.JsonFields.instant;

@Component
public class StarsSource implements FinancialSource {
    private static final String BASE = "/internal/finance/telegram/stars";
    private final FinanceWallets config;
    private final YtSyncRestClient client;

    public StarsSource(FinanceWallets config) {
        this.config = config;
        this.client = configured(config) ? YtSyncRestClient.forHistory(config.starsUrl()) : null;
    }

    private static boolean configured(FinanceWallets config) {
        if (config.starsBot() == null || !config.starsBot().matches("[0-9]{1,20}")
                || config.starsToken() == null || config.starsToken().isBlank() || config.starsUrl() == null) return false;
        try {
            var uri = URI.create(config.starsUrl());
            return uri.getHost() != null && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null
                    && ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost()));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Override
    public String code() {
        return "TELEGRAM";
    }

    @Override
    public Capability capability(String project) {
        if (!LIS_TM.equals(project)) return Capability.unavailable(project, code(), NOT_SUPPORTED);
        if (client == null) return Capability.unavailable(project, code(), NOT_CONFIGURED);
        String account = "telegram-" + FinanceIdentity.digest(List.of(code(), config.starsBot()));
        return new Capability(project, code(), account, "DEDICATED_BOT", AVAILABLE, AVAILABLE, AVAILABLE,
                List.of(StreamType.STARS), List.of("OFFSET_FULL_SCAN", "FRAGMENT_ONLY", "WITHDRAWABLE_UNKNOWN"));
    }

    private JsonObject get(String suffix, Map<String, String> params) {
        var headers = Map.of("Authorization", "Bearer " + config.starsToken());
        var response = ReadFailure.require(client.fetchFromApi(HttpMethod.GET, BASE + suffix, headers, params,
                TypeToken.get(JsonObject.class)));
        if (!config.starsBot().equals(id(response, "botId"))) throw new ReadFailure(403, 60);
        return response;
    }

    private BigDecimal stars(JsonObject item) {
        long units = exactField(item, "amount").longValueExact();
        int nano = exactField(item, "nanostarAmount").intValueExact();
        if (Math.abs((long) nano) >= 1_000_000_000 || units < 0 && nano > 0 || units > 0 && nano < 0) throw new IllegalArgumentException("Invalid Stars");
        return MoneyMath.exact(BigDecimal.valueOf(units).add(BigDecimal.valueOf(nano, 9)));
    }

    @Override
    public List<WalletBalance> balances(Capability source) {
        var balance = stars(get("/balance", Map.of()));
        return List.of(WalletBalance.of("XTR", null, balance, null, null, null, "TOTAL_ONLY"));
    }

    @Override
    public SourcePage read(Capability source, StreamType stream, FinanceWindow window, String cursor) {
        int offset = cursor == null ? 0 : Integer.parseInt(cursor);
        var response = get("/transactions", Map.of("offset", String.valueOf(offset), "limit", String.valueOf(ProviderPage.MAX_ROWS)));
        var items = response.getAsJsonArray("items");
        if (items.size() > ProviderPage.MAX_ROWS || exactField(response, "offset").intValueExact() != offset) {
            throw new IllegalArgumentException("Invalid Stars page");
        }
        var next = exactField(response, "nextOffset");
        if (!response.has("nextOffset") || next != null && (items.isEmpty()
                || next.intValueExact() != Math.addExact(offset, items.size()))) {
            throw new IllegalArgumentException("Invalid Stars continuation");
        }
        var rows = new ArrayList<Movement>();
        for (var item : items) rows.add(transaction(source, item.getAsJsonObject()));
        String continuation = next == null ? null : Integer.toString(next.intValueExact());
        return new SourcePage(rows, continuation);
    }

    private Movement transaction(Capability source, JsonObject item) {
        var direction = FinanceDirection.valueOf(text(item, "direction"));
        boolean incoming = direction == FinanceDirection.IN;
        String partner = text(item, "partner");
        var kind = switch (partner) {
            case "fragment" -> incoming ? FinanceKind.WITHDRAWAL_REVERSAL : FinanceKind.WITHDRAWAL;
            case "invoice_payment" -> incoming ? FinanceKind.CREDIT : FinanceKind.REFUND;
            case "transfer" -> FinanceKind.TRANSFER;
            case "purchase" -> FinanceKind.PURCHASE;
            default -> FinanceKind.OTHER;
        };
        String raw = text(item, "status");
        var status = switch (String.valueOf(raw)) {
            case "succeeded" -> SUCCEEDED;
            case "posted" -> kind == FinanceKind.WITHDRAWAL ? UNKNOWN : SUCCEEDED;
            case "pending" -> PENDING;
            case "failed" -> FAILED;
            default -> UNKNOWN;
        };
        if (direction == FinanceDirection.UNKNOWN) throw new IllegalArgumentException("Missing Stars direction");
        var amount = FinanceMoney.fromAmounts(stars(item), "XTR", null, null);
        boolean refunded = kind == FinanceKind.WITHDRAWAL && status == FAILED;
        var actual = status == SUCCEEDED || refunded ? amount : null;
        String limitation = refunded || kind == FinanceKind.WITHDRAWAL_REVERSAL ? "MATCH_FRAGMENT_PAIR_BY_SOURCE_ID" : null;
        var occurred = status == SUCCEEDED ? instant(text(item, "occurredAt")) : null;
        return Movement.from(source, id(item, "id"), kind, direction).status(status).providerStatus(raw)
                .createdAt(instant(text(item, "createdAt"))).occurredAt(occurred).orderId(id(item, "orderId"))
                .original(amount).actual(actual).limitation(limitation).build();
    }

    @PreDestroy
    public void close() throws IOException {
        if (client != null) client.close();
    }
}
