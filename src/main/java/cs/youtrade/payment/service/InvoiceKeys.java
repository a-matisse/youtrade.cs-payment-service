package cs.youtrade.payment.service;

import io.lettuce.core.cluster.SlotHash;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import java.nio.charset.StandardCharsets;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class InvoiceKeys {
    public static String prefix(String streamName, String provider) {
        int openingBrace = streamName.indexOf('{');
        int closingBrace = streamName.indexOf('}', openingBrace + 1);
        if (openingBrace >= 0 && closingBrace > openingBrace + 1) {
            String tag = streamName.substring(openingBrace + 1, closingBrace);
            return taggedInvoiceKeyPrefix(provider, streamName, tag);
        }
        if (!streamName.isEmpty() && streamName.indexOf('}') < 0) {
            return "{" + streamName + "}:" + provider + ":";
        }
        return taggedInvoiceKeyPrefix(provider, streamName, slotTag(streamName));
    }

    private static String taggedInvoiceKeyPrefix(String provider, String streamName, String tag) {
        return "{" + tag + "}:" + provider + ":stream:" + streamName + ":";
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
}
