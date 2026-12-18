package com.chatserver.models.protocol;

public final class ProtocolErrorCodes {

    public static final String INVALID_JSON = "INVALID_JSON";
    public static final String UNKNOWN_TYPE = "UNKNOWN_TYPE";
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String NOT_IMPLEMENTED = "NOT_IMPLEMENTED";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    public static final String ROOM_NOT_FOUND = "ROOM_NOT_FOUND";
    public static final String USER_NOT_FOUND = "USER_NOT_FOUND";
    public static final String INVALID_PASSWORD = "INVALID_PASSWORD";
    public static final String NOT_A_MEMBER = "NOT_A_MEMBER";
    public static final String CONFLICT = "CONFLICT";

    private ProtocolErrorCodes() {
    }
}
