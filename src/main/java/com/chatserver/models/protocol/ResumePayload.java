package com.chatserver.models.protocol;

public record ResumePayload(Long roomId, Long userId, Long lastSeenSequence, Integer limit) {
}
