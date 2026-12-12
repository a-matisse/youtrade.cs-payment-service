package cs.youtrade.payment.platega;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cs.youtrade.payment.api.PaymentStatus;
import cs.youtrade.payment.api.TopUpType;
import cs.youtrade.payment.api.event.UserPaymentProcedureDto;
import cs.youtrade.payment.service.platega.PlategaEventPublisher;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.output.CommandOutput;
import io.lettuce.core.output.IntegerOutput;
import io.lettuce.core.output.StatusOutput;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnection;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class PlategaRedisIntegrationTest {
    private static final UUID TRANSACTION = UUID.fromString("d6471244-cd5f-4a8e-9efe-5ef0db212954");
    private static final UUID OTHER_TRANSACTION = UUID.fromString("2d20551b-e457-41c9-832e-43178fe3479b");
    private static final String PROJECT = "lis-tm";
    private static final String PAYLOAD = "issued-order";
    private static final String OTHER_PAYLOAD = "other-order";
    private static final String FIRST_CONFIRMATION = "2026-12-11T08:35:00Z";
    private static final String REPEAT = "2026-12-11T08:40:00Z";
    private static final long RETENTION_DAYS = 30;
    private static final Duration SHORTER_RETENTION = Duration.ofMinutes(5);
    private static final ObjectMapper JSON = new ObjectMapper();

    private LettuceConnectionFactory factory;
    private StringRedisTemplate redis;
    private PlategaEventPublisher publisher;
    private final String stream = "ps004-test-" + UUID.randomUUID();
    private final String marker = "{" + stream + "}:platega:" + PROJECT + ":" + TRANSACTION;
    private final String otherMarker = "{" + stream + "}:platega:" + PROJECT + ":" + OTHER_TRANSACTION;

    @BeforeEach
    void setUp() {
        String port = System.getProperty("platega.test.redis.port");
        assumeTrue(port != null, "Use platega.test.redis.port with an isolated Redis instance");
        factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration("127.0.0.1", Integer.parseInt(port)));
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
        publisher = new PlategaEventPublisher(redis, stream, RETENTION_DAYS);
        publisher.register(PROJECT, TRANSACTION, PAYLOAD);
    }

    @AfterEach
    void cleanUp() {
        if (factory != null) {
            try {
                redis.delete(List.of(stream, marker, otherMarker));
            } finally {
                factory.destroy();
            }
        }
    }

    @Test
    void cancellationCanBeFollowedByConfirmationButCannotOverrideIt() throws Exception {
        assertTtlAtMost(Duration.ofDays(RETENTION_DAYS));
        assertTrue(redis.expire(marker, SHORTER_RETENTION));
        publisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.CANCELLED, null));
        assertTtlAtMost(SHORTER_RETENTION);
        publisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.CANCELLED, null));
        publisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.COMPLETED, FIRST_CONFIRMATION));
        publisher.register(PROJECT, TRANSACTION, PAYLOAD);
        publisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.CANCELLED, null));
        publisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.COMPLETED, REPEAT));
        assertTtlAtMost(SHORTER_RETENTION);
        var rows = redis.opsForStream().range(stream, Range.unbounded());
        assertNotNull(rows);
        assertEquals(2, rows.size());
        assertEquals("CANCELLED", JSON.readTree(rows.getFirst().getValue().get("payload").toString()).path("status").asText());
        JsonNode confirmed = JSON.readTree(rows.getLast().getValue().get("payload").toString());
        assertEquals("COMPLETED", confirmed.path("status").asText());
        assertEquals(FIRST_CONFIRMATION, confirmed.path("paidAt").asText());
    }

    @Test
    void parallelDeliveriesProduceOneEvent() throws Exception {
        Callable<Void> callback = () -> {
            publisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.COMPLETED, FIRST_CONFIRMATION));
            return null;
        };
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (var task : pool.invokeAll(List.of(callback, callback, callback, callback))) {
                task.get();
            }
        }
        assertEquals(1L, redis.opsForStream().size(stream));
    }

    @Test
    void taggedStreamsPublishIndependentlyEvenWhenTheyShareASlot() {
        String tag = "{" + stream + "}";
        String firstStream = tag + ":events";
        String secondStream = tag + ":other-events";
        String firstInvoice = tag + ":platega:stream:" + firstStream + ":" + PROJECT + ":" + TRANSACTION;
        String secondInvoice = tag + ":platega:stream:" + secondStream + ":" + PROJECT + ":" + TRANSACTION;
        var firstPublisher = new PlategaEventPublisher(redis, firstStream, RETENTION_DAYS);
        var secondPublisher = new PlategaEventPublisher(redis, secondStream, RETENTION_DAYS);
        try {
            firstPublisher.register(PROJECT, TRANSACTION, PAYLOAD);
            secondPublisher.register(PROJECT, TRANSACTION, OTHER_PAYLOAD);
            firstPublisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.COMPLETED, FIRST_CONFIRMATION));
            secondPublisher.publish(TRANSACTION, OTHER_PAYLOAD, event(PaymentStatus.COMPLETED, FIRST_CONFIRMATION));
            assertEquals(1L, redis.opsForStream().size(firstStream));
            assertEquals(1L, redis.opsForStream().size(secondStream));
        } finally {
            redis.delete(List.of(firstStream, firstInvoice, secondStream, secondInvoice));
        }
    }

    @Test
    void callbackNeedsItsExactInvoiceBindingEvenWithinTheSameProject() {
        var confirmed = event(PaymentStatus.COMPLETED, FIRST_CONFIRMATION);
        var missing = assertThrows(ResponseStatusException.class,
                () -> publisher.publish(OTHER_TRANSACTION, PAYLOAD, confirmed));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, missing.getStatusCode());
        assertEquals(0L, redis.opsForStream().size(stream));
        assertNull(redis.opsForValue().get(otherMarker));

        publisher.register(PROJECT, OTHER_TRANSACTION, OTHER_PAYLOAD);
        var mismatch = assertThrows(ResponseStatusException.class,
                () -> publisher.publish(OTHER_TRANSACTION, PAYLOAD, confirmed));
        assertEquals(HttpStatus.BAD_REQUEST, mismatch.getStatusCode());
        var duplicateId = assertThrows(ResponseStatusException.class,
                () -> publisher.register(PROJECT, OTHER_TRANSACTION, PAYLOAD));
        assertEquals(HttpStatus.BAD_GATEWAY, duplicateId.getStatusCode());
        assertEquals("ISSUED\n" + OTHER_PAYLOAD, redis.opsForValue().get(otherMarker));
        assertEquals(0L, redis.opsForStream().size(stream));
        publisher.publish(TRANSACTION, PAYLOAD, confirmed);
        assertEquals(1L, redis.opsForStream().size(stream));
    }

    @Test
    void absentOrForeignPayloadIsRejectedOnlyForAnIssuedInvoice() {
        assertDoesNotThrow(() -> publisher.rejectUnexpectedPayloadForIssuedInvoice(PROJECT, OTHER_TRANSACTION));
        var mismatch = assertThrows(ResponseStatusException.class,
                () -> publisher.rejectUnexpectedPayloadForIssuedInvoice(PROJECT, TRANSACTION));
        assertEquals(HttpStatus.BAD_REQUEST, mismatch.getStatusCode());
        assertEquals("ISSUED\n" + PAYLOAD, redis.opsForValue().get(marker));
        assertEquals(0L, redis.opsForStream().size(stream));
    }

    @Test
    void callbackCannotPublishWhenTheBindingHasExpired() throws Exception {
        assertTrue(redis.expire(marker, Duration.ofMillis(1)));
        for (int attempt = 0; attempt < 20 && Boolean.TRUE.equals(redis.hasKey(marker)); attempt++) {
            Thread.sleep(10);
        }
        assertFalse(redis.hasKey(marker));
        var callback = assertThrows(ResponseStatusException.class,
                () -> publisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.COMPLETED, FIRST_CONFIRMATION)));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, callback.getStatusCode());
        assertEquals(0L, redis.opsForStream().size(stream));
    }

    @Test
    void failedAppendsCanBeRetriedWhenSetIsAllowedAndDelIsDenied() {
        String username = "ps004-" + UUID.randomUUID();
        String password = "local-acl-fixture";
        assertEquals("OK", acl(new StatusOutput<>(ByteArrayCodec.INSTANCE),
                "SETUSER", username, "reset", "on", ">" + password, "~" + stream, "~" + marker,
                "+@connection", "+get", "+set", "+eval", "+evalsha", "+xadd"));
        var limitedConfig = new RedisStandaloneConfiguration("127.0.0.1",
                Integer.parseInt(System.getProperty("platega.test.redis.port")));
        limitedConfig.setUsername(username);
        limitedConfig.setPassword(password);
        var limitedFactory = new LettuceConnectionFactory(limitedConfig);
        try {
            limitedFactory.afterPropertiesSet();
            var limited = new StringRedisTemplate(limitedFactory);
            assertThrows(DataAccessException.class, () -> limited.delete(marker));
            assertFailedAppendsCanBeRetried(new PlategaEventPublisher(limited, stream, RETENTION_DAYS));
        } finally {
            limitedFactory.destroy();
            assertEquals(1L, acl(new IntegerOutput<>(ByteArrayCodec.INSTANCE), "DELUSER", username));
        }
    }

    private void assertFailedAppendsCanBeRetried(PlategaEventPublisher limitedPublisher) {
        assertTrue(redis.expire(marker, SHORTER_RETENTION));
        redis.opsForValue().set(stream, "not-a-stream");
        var firstError = assertThrows(ResponseStatusException.class,
                () -> limitedPublisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.CANCELLED, null)));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, firstError.getStatusCode());
        assertEquals("ISSUED\n" + PAYLOAD, redis.opsForValue().get(marker));
        assertTtlAtMost(SHORTER_RETENTION);

        redis.delete(stream);
        limitedPublisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.CANCELLED, null));
        assertEquals(1L, redis.opsForStream().size(stream));
        redis.delete(stream);
        redis.opsForValue().set(stream, "not-a-stream");
        var secondError = assertThrows(ResponseStatusException.class,
                () -> limitedPublisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.COMPLETED, FIRST_CONFIRMATION)));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, secondError.getStatusCode());
        assertEquals("CANCELLED\n" + PAYLOAD, redis.opsForValue().get(marker));
        assertTtlAtMost(SHORTER_RETENTION);

        redis.delete(stream);
        limitedPublisher.publish(TRANSACTION, PAYLOAD, event(PaymentStatus.COMPLETED, REPEAT));
        assertEquals("COMPLETED\n" + PAYLOAD, redis.opsForValue().get(marker));
        assertEquals(1L, redis.opsForStream().size(stream));
    }

    private void assertTtlAtMost(Duration retention) {
        var remaining = redis.getExpire(marker, TimeUnit.MILLISECONDS);
        assertNotNull(remaining);
        assertTrue(remaining > 0 && remaining <= retention.toMillis(), () -> "Unexpected TTL: " + remaining);
    }

    private Object acl(CommandOutput<byte[], byte[], ?> output, String... args) {
        var bytes = Arrays.stream(args).map(s -> s.getBytes(StandardCharsets.UTF_8)).toArray(byte[][]::new);
        try (var connection = (LettuceConnection) factory.getConnection()) {
            return connection.execute("ACL", output, bytes);
        }
    }

    private static UserPaymentProcedureDto event(PaymentStatus status, String paidAt) {
        return UserPaymentProcedureDto.builder().project(PROJECT).id("test-order").amount(BigDecimal.TEN)
                .type(TopUpType.PLATEGA).status(status).paidAt(paidAt).build();
    }
}
