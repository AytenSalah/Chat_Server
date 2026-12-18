package com.chatserver.models.protocol;

import java.util.List;

public record HistoryResponsePayload(
        long roomId,
        long afterSequence,
        int limit,
        boolean hasMore,
        List<ChatMessagePayload> messages
) {
}
