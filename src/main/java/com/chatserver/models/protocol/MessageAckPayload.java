package com.chatserver.models.protocol;

import java.util.UUID;

public record MessageAckPayload(
        long messageId,
        long roomId,
        long senderId,
        UUID clientMessageId,
        long sequenceNumber
) {
}
