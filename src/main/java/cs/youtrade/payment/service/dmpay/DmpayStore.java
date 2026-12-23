package cs.youtrade.payment.service.dmpay;

import com.google.gson.Gson;
import cs.youtrade.payment.api.event.UserPaymentProcedureDto;
import cs.youtrade.payment.api.PaymentStatus;
import cs.youtrade.payment.service.InvoiceKeys;
import cs.youtrade.payment.util.gson.PaymentEventJson;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

@Component
@Slf4j
public class DmpayStore {
    private static final Gson JSON = new Gson();
    private static final String INTENT = "INTENT\n";
    private final StringRedisTemplate redis;
    private final String stream;
    private final String prefix;
    private final Duration ttl;
    private final DefaultRedisScript<Long> script = new DefaultRedisScript<>();

    public DmpayStore(StringRedisTemplate redis, @Value("${youtrade.payment.redis.stream.name}") String stream,
                      @Value("${youtrade.payment.dmpay.invoice-retention-days}") long days) {
        if (days <= 0) throw new IllegalArgumentException("Invalid DMpay retention");
        this.redis = redis;
        this.stream = stream;
        prefix = InvoiceKeys.prefix(stream, "dmpay");
        ttl = Duration.ofDays(days);
        script.setLocation(new ClassPathResource("redis/platega-publish.lua"));
        script.setResultType(Long.class);
    }

    public boolean reserve(String order, BigDecimal amount) {
        try {
            if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(prefix + order, INTENT + amount, ttl))) {
                return true;
            }
            var current = read(order);
            var rub = current.startsWith(INTENT) ? new BigDecimal(current.substring(INTENT.length()))
                    : binding(current).amount();
            if (rub.compareTo(amount) != 0) throw conflict();
            return false;
        } catch (DataAccessException ex) {
            throw unavailable();
        }
    }

    public DmpayBinding forRefresh(String order) {
        String current = read(order);
        try {
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(prefix + "poll:" + order, "1",
                    Duration.ofSeconds(5)))) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Wait before refreshing DMpay");
            }
        } catch (DataAccessException ex) {
            throw unavailable();
        }
        return current.startsWith(INTENT) ? null : binding(current);
    }

    private static DmpayBinding binding(String current) {
        return JSON.fromJson(current.substring(current.indexOf('\n') + 1), DmpayBinding.class);
    }

    private String read(String order) {
        try {
            String value = redis.opsForValue().get(prefix + order);
            if (value == null) throw unavailable();
            return value;
        } catch (DataAccessException ex) {
            throw unavailable();
        }
    }

    public DmpayBinding forCalculation(String order, DmpayBinding verified) {
        var current = read(order);
        if (current.startsWith(INTENT)) return verified;
        if (binding(current).calculation() == null) return verified.legacy();
        return verified;
    }

    public PaymentStatus bind(String order, DmpayBinding invoice) {
        return status(execute(order, JSON.toJson(invoice), "", "", "bind", invoice.amount().toPlainString()));
    }

    public PaymentStatus publish(String order, DmpayBinding invoice, UserPaymentProcedureDto event) {
        var current = read(order);
        if (current.startsWith(INTENT)) throw unavailable();
        long result = execute(order, JSON.toJson(invoice), event.getStatus().name(),
                PaymentEventJson.serialize(event), event.getFinance().providerStatus());
        if (result == 5) {
            log.warn("DMpay dispute after payment, manual review required for invoice {}", invoice.id());
        }
        return status(result);
    }

    private static PaymentStatus status(long result) {
        return switch ((int) result) {
            case 1 -> PaymentStatus.PENDING;
            case 5, 6 -> PaymentStatus.COMPLETED;
            case 7 -> PaymentStatus.CANCELLED;
            default -> throw unavailable();
        };
    }

    private long execute(String order, String... args) {
        try {
            Long result = redis.execute(script, List.of(stream, prefix + order), (Object[]) args);
            if (result == null || result == 2) throw unavailable();
            if (result == 3) throw conflict();
            return result;
        } catch (DataAccessException ex) {
            throw unavailable();
        }
    }

    public static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "DMpay invoice conflict");
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "DMpay binding unavailable");
    }
}
