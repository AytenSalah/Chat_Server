package com.chatserver.models.protocol;

public enum ServerMessageType {
    JOIN_SUCCESS,
    UNSUBSCRIBE_SUCCESS,
    MESSAGE_ACK,
    NEW_MESSAGE,
    HISTORY_RESPONSE,
    ERROR
}
