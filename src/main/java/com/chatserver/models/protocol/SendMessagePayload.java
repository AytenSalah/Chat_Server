package com.chatserver.models.protocol;

import java.util.UUID;

public record SendMessagePayload(Long roomId, Long senderId, UUID clientMessageId, String content) {
}
