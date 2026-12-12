package cs.youtrade.payment.platega;

import cs.youtrade.payment.service.platega.PlategaEventPublisher;
import io.lettuce.core.cluster.SlotHash;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class PlategaEventPublisherTest {
    @ParameterizedTest
    @ValueSource(strings = {"youtrade-payment", "{payments}:events", "{payments}:повторы",
            "payments{{nested}}", "payments{}{fallback}", "payments}legacy"})
    void invoiceKeyUsesTheConfiguredStreamsRedisSlot(String stream) {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock();
        var duration = Duration.ofDays(30);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), eq("ISSUED\npayload"), eq(duration))).thenReturn(true);
        var publisher = new PlategaEventPublisher(redis, stream, 30);
        publisher.register("lis-tm", UUID.randomUUID(), "payload");

        var invoiceKey = ArgumentCaptor.forClass(String.class);
        verify(values).setIfAbsent(invoiceKey.capture(), eq("ISSUED\npayload"), eq(duration));
        int streamSlot = SlotHash.getSlot(stream.getBytes(StandardCharsets.UTF_8));
        int invoiceSlot = SlotHash.getSlot(invoiceKey.getValue().getBytes(StandardCharsets.UTF_8));
        assertEquals(streamSlot, invoiceSlot);
    }
}
