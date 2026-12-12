package com.chatserver.models.protocol;

public record FetchHistoryPayload(Long roomId, Long userId, Long afterSequence, Integer limit) {
}
