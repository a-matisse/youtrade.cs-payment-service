package cs.youtrade.payment.service.platega;

import cs.youtrade.payment.api.event.UserPaymentProcedureDto;
import cs.youtrade.payment.util.gson.PaymentEventJson;
import cs.youtrade.payment.service.InvoiceKeys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Component
public class PlategaEventPublisher {
    private static final String ISSUED = "ISSUED\n";
    private static final long MISSING_INVOICE = 2;
    private static final long PAYLOAD_MISMATCH = 3;

    private final StringRedisTemplate redis;
    private final String streamName;
    private final String invoiceKeyPrefix;
    private final Duration invoiceRetention;
    private final DefaultRedisScript<Long> publishScript;

    public PlategaEventPublisher(StringRedisTemplate redis,
                                @Value("${youtrade.payment.redis.stream.name}") String streamName,
                                @Value("${youtrade.payment.platega.invoice-retention-days}") long invoiceRetentionDays) {
        if (invoiceRetentionDays <= 0) {
            throw new IllegalArgumentException("Platega invoice retention must be positive");
        }
        this.redis = redis;
        this.streamName = streamName;
        this.invoiceKeyPrefix = InvoiceKeys.prefix(streamName, "platega");
        this.invoiceRetention = Duration.ofDays(invoiceRetentionDays);
        publishScript = new DefaultRedisScript<>();
        publishScript.setLocation(new ClassPathResource("redis/platega-publish.lua"));
        publishScript.setResultType(Long.class);
    }

    public void register(String project, UUID transactionId, String payload) {
        String invoice = invoiceKey(project, transactionId);
        try {
            Boolean inserted = redis.opsForValue().setIfAbsent(invoice, ISSUED + payload, invoiceRetention);
            if (inserted == null) {
                throw unavailable();
            }
            if (inserted) {
                return;
            }
            String existing = redis.opsForValue().get(invoice);
            if (existing == null) {
                throw unavailable();
            }
            if (!existing.endsWith("\n" + payload)) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Platega transaction is already bound to another invoice");
            }
        } catch (DataAccessException e) {
            throw unavailable();
        }
    }

    public void rejectUnexpectedPayloadForIssuedInvoice(String project, UUID transactionId) {
        try {
            if (redis.opsForValue().get(invoiceKey(project, transactionId)) != null) {
                throw payloadMismatch();
            }
        } catch (DataAccessException e) {
            throw unavailable();
        }
    }

    public void publish(UUID transactionId, String payload, UserPaymentProcedureDto event) {
        String invoice = invoiceKey(event.getProject(), transactionId);
        Long result;
        try {
            result = redis.execute(publishScript, List.of(streamName, invoice),
                    payload, event.getStatus().name(), PaymentEventJson.serialize(event));
        } catch (DataAccessException e) {
            throw unavailable();
        }
        if (result == null) {
            throw unavailable();
        }
        if (result == MISSING_INVOICE) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Platega invoice binding is unavailable");
        }
        if (result == PAYLOAD_MISMATCH) {
            throw payloadMismatch();
        }
    }

    private String invoiceKey(String project, UUID transactionId) {
        return invoiceKeyPrefix + project + ":" + transactionId;
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Platega payment storage is temporarily unavailable");
    }

    private static ResponseStatusException payloadMismatch() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Platega callback does not match the issued invoice");
    }
}
