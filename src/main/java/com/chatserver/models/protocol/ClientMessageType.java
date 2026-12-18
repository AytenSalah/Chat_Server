package com.chatserver.models.protocol;

public enum ClientMessageType {
    JOIN_ROOM,
    UNSUBSCRIBE_ROOM,
    SEND_MESSAGE,
    FETCH_HISTORY,
    RESUME
}
