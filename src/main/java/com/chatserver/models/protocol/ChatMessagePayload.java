package com.chatserver.models.protocol;

import java.time.Instant;
import java.util.UUID;

public record ChatMessagePayload(
        long messageId,
        long roomId,
        long senderId,
        UUID clientMessageId,
        long sequenceNumber,
        String content,
        Instant createdAt
) {
}
