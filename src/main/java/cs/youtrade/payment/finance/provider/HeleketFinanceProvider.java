package cs.youtrade.payment.finance.provider;

import com.google.gson.JsonObject;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.util.finance.FinanceIdentity;
import cs.youtrade.payment.finance.dto.FinanceInvoice;
import cs.youtrade.payment.util.heleket.HeleketCommunicationEndpoint;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class HeleketFinanceProvider implements FinanceProvider {
    private static final int MAX_SOURCE_CURSOR_LENGTH = 1024;
    private final HeleketCommunicationEndpoint endpoint;
    private final PaymentProjects projects;

    @Override
    public TopUpType type() {
        return TopUpType.HELEKET;
    }

    @Override
    public String account(String project) {
        if (!projects.hasHeleket(project)) {
            return null;
        }
        return FinanceIdentity.account(type(), projects.heleket(project).merchantId());
    }

    @Override
    public ProviderPage fetch(String project, LocalDate from, LocalDate to, String cursor, Instant observedAt) {
        var credentials = projects.heleket(project);
        var source = endpoint.listInvoicePage(credentials, from, to, cursor);
        String nextCursor = next(source, cursor);
        var items = source.getAsJsonArray("items");
        String account = FinanceIdentity.account(type(), credentials.merchantId());
        var invoices = new ArrayList<FinanceInvoice>();
        for (var item : items) {
            if (!item.isJsonObject()) {
                throw new IllegalArgumentException("Invalid Heleket invoice");
            }
            invoices.add(HeleketFinanceMapper.map(project, account, item.getAsJsonObject(), observedAt));
        }
        return new ProviderPage(List.copyOf(invoices), nextCursor);
    }

    static String next(JsonObject source, String cursor) {
        if (!source.has("items") || !source.get("items").isJsonArray()
                || !source.has("paginate") || !source.get("paginate").isJsonObject()) {
            throw new IllegalArgumentException("Invalid Heleket page");
        }
        var items = source.getAsJsonArray("items");
        if (items.size() > ProviderPage.MAX_ROWS) {
            throw new IllegalArgumentException("Invalid Heleket page size");
        }
        var next = source.getAsJsonObject("paginate").get("nextCursor");
        String nextCursor = null;
        if (next != null && !next.isJsonNull()) {
            if (!next.isJsonPrimitive() || !next.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException("Invalid Heleket pagination");
            }
            nextCursor = next.getAsString();
            if (nextCursor.isBlank() || nextCursor.length() > MAX_SOURCE_CURSOR_LENGTH || nextCursor.equals(cursor)) {
                throw new IllegalArgumentException("Invalid Heleket pagination");
            }
        }
        return nextCursor;
    }
}
