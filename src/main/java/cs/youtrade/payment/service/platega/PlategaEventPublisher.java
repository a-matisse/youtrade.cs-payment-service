package cs.youtrade.payment.service.platega;

import cs.youtrade.payment.api.event.UserPaymentProcedureDto;
import cs.youtrade.payment.util.gson.PaymentEventJson;
import io.lettuce.core.cluster.SlotHash;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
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
        this.invoiceKeyPrefix = invoiceKeyPrefix(streamName);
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

    private static String invoiceKeyPrefix(String streamName) {
        int openingBrace = streamName.indexOf('{');
        int closingBrace = streamName.indexOf('}', openingBrace + 1);
        if (openingBrace >= 0 && closingBrace > openingBrace + 1) {
            String tag = streamName.substring(openingBrace + 1, closingBrace);
            return taggedInvoiceKeyPrefix(streamName, tag);
        }
        if (!streamName.isEmpty() && streamName.indexOf('}') < 0) {
            return "{" + streamName + "}:platega:";
        }
        return taggedInvoiceKeyPrefix(streamName, slotTag(streamName));
    }

    private static String taggedInvoiceKeyPrefix(String streamName, String tag) {
        return "{" + tag + "}:platega:stream:" + streamName + ":";
    }

    private static String slotTag(String streamName) {
        int streamSlot = SlotHash.getSlot(streamName.getBytes(StandardCharsets.UTF_8));
        // A leading 1 keeps the binary tags the same length. The remaining 14 bits cover all Redis slots.
        for (int suffix = 0; suffix < SlotHash.SLOT_COUNT; suffix++) {
            String tag = Integer.toBinaryString(SlotHash.SLOT_COUNT + suffix);
            if (SlotHash.getSlot(tag) == streamSlot) {
                return tag;
            }
        }
        throw new IllegalStateException("Cannot find a Redis hash tag for the payment stream");
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Platega payment storage is temporarily unavailable");
    }

    private static ResponseStatusException payloadMismatch() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Platega callback does not match the issued invoice");
    }
}
