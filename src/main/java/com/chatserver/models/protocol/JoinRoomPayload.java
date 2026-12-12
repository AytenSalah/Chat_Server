package com.chatserver.models.protocol;

public record JoinRoomPayload(Long roomId, Long userId, String password) {
}
