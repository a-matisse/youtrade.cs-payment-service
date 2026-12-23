package cs.youtrade.payment.service.dmpay;

import cs.youtrade.payment.api.PaymentStatus;
import cs.youtrade.payment.config.DmpayCredentials;
import cs.youtrade.payment.config.PaymentProjects;
import cs.youtrade.payment.util.dmpay.DmpayEndpoint;
import cs.youtrade.payment.util.dmpay.dto.DmpayInvoice;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class DmpayPaymentService {
    private final PaymentProjects projects;
    private final DmpayRates rates;
    private final DmpayEndpoint endpoint;
    private final DmpayStore store;

    public DmpayCheckout create(String project, String id, BigDecimal amount) {
        var credentials = projects.dmpay(project);
        String order = order(project, id);
        if (!DmpayRates.positive(amount) || amount.stripTrailingZeros().scale() > 2) throw invalid();
        var terms = rates.terms(project);
        if (amount.compareTo(terms.minimum()) < 0 || amount.compareTo(terms.maximum()) > 0) throw invalid();
        var rub = amount.setScale(2);
        var invoice = issue(credentials, order, rub);
        var binding = verifiedBinding(invoice, order, HttpStatus.BAD_GATEWAY);
        if (!binding.amount().equals(rub)) throw DmpayStore.conflict();
        var state = store.bind(order, binding);
        if (!"pending".equals(invoice.status())) {
            publish(project, id, invoice, binding);
            throw DmpayStore.conflict();
        }
        if (state != PaymentStatus.PENDING || !Instant.now().isBefore(Instant.parse(binding.expires()))) throw DmpayStore.conflict();
        if (!validUrl(invoice.url())) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid DMpay checkout URL");
        }
        return new DmpayCheckout(binding, invoice.url());
    }

    private DmpayInvoice issue(DmpayCredentials credentials, String order, BigDecimal rub) {
        boolean fresh = store.reserve(order, rub);
        if (!fresh) {
            var existing = store.forRefresh(order);
            if (existing != null) return endpoint.status(credentials, existing.id());
        }
        DmpayInvoice issued;
        try {
            issued = endpoint.create(credentials, order, rub);
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode() != HttpStatus.CONFLICT && ex.getStatusCode() != HttpStatus.BAD_GATEWAY) throw ex;
            try {
                return lookup(credentials, order);
            } catch (ResponseStatusException ignored) {
                throw ex;
            }
        }
        if (fresh) return issued;
        var saved = verify(issued, order, HttpStatus.BAD_GATEWAY);
        var current = endpoint.status(credentials, saved.id());
        if (!saved.equals(verify(current, order, HttpStatus.BAD_GATEWAY))) throw DmpayStore.conflict();
        return current;
    }

    public void notifyPayment(String project, DmpayInvoice invoice) {
        var prefix = project + ":";
        if (invoice.orderId() == null || !invoice.orderId().startsWith(prefix)) return;
        String id = invoice.orderId().substring(prefix.length());
        var order = order(project, id);
        if ("pending".equals(invoice.status())) throw invalid();
        var binding = verifiedBinding(invoice, order, HttpStatus.BAD_REQUEST);
        try {
            publish(project, id, invoice, binding);
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode() == HttpStatus.CONFLICT) throw invalid();
            throw ex;
        }
    }

    public DmpayResult refresh(String project, String id) {
        var credentials = projects.dmpay(project);
        String order = order(project, id);
        var existing = store.forRefresh(order);
        var invoice = existing == null ? lookup(credentials, order) : endpoint.status(credentials, existing.id());
        var binding = verifiedBinding(invoice, order, HttpStatus.BAD_GATEWAY);
        var status = store.bind(order, binding);
        if (!"pending".equals(invoice.status())) {
            status = publish(project, id, invoice, binding);
        }
        return new DmpayResult(status, invoice.status());
    }

    private DmpayInvoice lookup(DmpayCredentials credentials, String order) {
        var found = verify(endpoint.lookup(credentials, order), order, HttpStatus.BAD_GATEWAY);
        var current = endpoint.status(credentials, found.id());
        if (!found.equals(verify(current, order, HttpStatus.BAD_GATEWAY))) throw DmpayStore.conflict();
        return current;
    }

    private PaymentStatus publish(String project, String id, DmpayInvoice invoice, DmpayBinding binding) {
        var event = DmpayFinanceMapper.event(project, id, binding, invoice);
        return store.publish(invoice.orderId(), binding, event);
    }

    private DmpayBinding verifiedBinding(DmpayInvoice invoice, String order, HttpStatus status) {
        var binding = store.forCalculation(order, verify(invoice, order, status));
        try {
            binding.usd();
        } catch (ArithmeticException ex) {
            throw new ResponseStatusException(status, "Invalid DMpay valuation");
        }
        return binding;
    }

    private static DmpayBinding verify(DmpayInvoice invoice, String order, HttpStatus status) {
        try {
            return DmpayBinding.verify(invoice, order);
        } catch (IllegalArgumentException | ArithmeticException ex) {
            throw new ResponseStatusException(status, "Invalid DMpay payment");
        }
    }

    private static String order(String project, String id) {
        if (id == null || !id.matches("[A-Za-z0-9._:-]+") || project.length() + id.length() > 99) throw invalid();
        return project + ":" + id;
    }

    private static boolean validUrl(String value) {
        if (value == null || value.length() > 2048) return false;
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid DMpay payment");
    }
}
