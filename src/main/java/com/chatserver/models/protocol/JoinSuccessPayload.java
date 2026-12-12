package com.chatserver.models.protocol;

public record JoinSuccessPayload(long roomId, long userId, long latestSequence) {
}
