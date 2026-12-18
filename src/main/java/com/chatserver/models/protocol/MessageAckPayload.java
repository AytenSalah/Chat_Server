package com.chatserver.models.protocol;

import java.time.Instant;
import java.util.UUID;

public record MessageAckPayload(
        long messageId,
        long roomId,
        long senderId,
        UUID clientMessageId,
        long sequenceNumber,
        String content,
        Instant createdAt,
        boolean duplicate
) {
}
