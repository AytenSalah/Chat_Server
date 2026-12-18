package com.chatserver.services;

import com.chatserver.exception.ApiException;
import com.chatserver.models.protocol.ClientMessageType;
import com.chatserver.models.protocol.ProtocolErrorCodes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class ProtocolService {

    private final ChatService chatService;
    private final ObjectMapper objectMapper;
    private final int maxContentLength;
    private final int maxHistoryLimit;
    private final int defaultHistoryLimit;

    @Autowired
    public ProtocolService(ChatService chatService, ObjectMapper objectMapper) {
        this(chatService, objectMapper, 4000, 50, 100);
    }

    public ProtocolService(ChatService chatService, ObjectMapper objectMapper,
                           int maxContentLength, int defaultHistoryLimit, int maxHistoryLimit) {
        this.chatService = chatService;
        this.objectMapper = objectMapper;
        this.maxContentLength = maxContentLength;
        this.defaultHistoryLimit = defaultHistoryLimit;
        this.maxHistoryLimit = maxHistoryLimit;
    }

    public String process(long authenticatedUserId, String json) {
        JsonNode root;
        String requestId = null;
        try {
            root = objectMapper.readTree(json);
            if (root == null || !root.isObject()) {
                return error(null, ProtocolErrorCodes.INVALID_JSON, "Invalid JSON");
            }
            if (root.has("requestId") && !root.get("requestId").isNull()) {
                requestId = root.get("requestId").asText();
            }
            if (!root.has("type") || root.get("type").isNull()) {
                return error(requestId, ProtocolErrorCodes.INVALID_JSON, "Message type is required");
            }
            ClientMessageType type;
            try {
                type = ClientMessageType.valueOf(root.get("type").asText());
            } catch (IllegalArgumentException ex) {
                return error(requestId, ProtocolErrorCodes.UNKNOWN_TYPE, "Unknown message type");
            }
            JsonNode payload = root.has("payload") ? root.get("payload") : objectMapper.createObjectNode();
            if (!payload.isObject()) {
                return error(requestId, ProtocolErrorCodes.VALIDATION_ERROR, "Payload must be an object");
            }
            return switch (type) {
                case JOIN_ROOM -> joinRoom(requestId, authenticatedUserId, payload);
                case SEND_MESSAGE -> sendMessage(requestId, authenticatedUserId, payload);
                case FETCH_HISTORY -> fetchHistory(requestId, authenticatedUserId, payload);
                case RESUME -> resume(requestId, authenticatedUserId, payload);
            };
        } catch (ApiException ex) {
            return error(requestId, ex.getCode(), ex.getMessage());
        } catch (Exception ex) {
            if (ex instanceof com.fasterxml.jackson.core.JsonProcessingException) {
                return error(requestId, ProtocolErrorCodes.INVALID_JSON, "Malformed JSON");
            }
            return error(requestId, ProtocolErrorCodes.INTERNAL_ERROR, "Internal server error");
        }
    }

    public String handleMessage(long authenticatedUserId, String json) {
        return process(authenticatedUserId, json);
    }

    public String handleClientMessage(long authenticatedUserId, String json) {
        return process(authenticatedUserId, json);
    }

    private String joinRoom(String requestId, long userId, JsonNode payload) {
        long roomId = requiredLong(payload, "roomId");
        rejectIfPresent(payload, "userId", userId);
        String password = payload.has("password") ? payload.get("password").asText("") : "";
        var result = chatService.joinRoom(roomId, userId, password);
        return serverEnvelope(requestId, "JOIN_SUCCESS", result);
    }

    private String sendMessage(String requestId, long userId, JsonNode payload) {
        long roomId = requiredLong(payload, "roomId");
        rejectIfPresent(payload, "senderId", userId);
        String uuidText = requiredText(payload, "clientMessageId");
        UUID clientMessageId;
        try {
            clientMessageId = UUID.fromString(uuidText);
            if (!uuidText.equalsIgnoreCase(clientMessageId.toString())) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException ex) {
            return error(requestId, ProtocolErrorCodes.VALIDATION_ERROR, "clientMessageId must be a canonical UUID");
        }
        String content = requiredText(payload, "content");
        if (content.length() > maxContentLength) {
            return error(requestId, ProtocolErrorCodes.VALIDATION_ERROR,
                    "Message content exceeds maximum length");
        }
        var result = chatService.sendMessage(roomId, userId, clientMessageId, content);
        return serverEnvelope(requestId, "MESSAGE_ACK", result);
    }

    private String fetchHistory(String requestId, long userId, JsonNode payload) {
        long roomId = requiredLong(payload, "roomId");
        rejectIfPresent(payload, "userId", userId);
        long after = payload.has("afterSequence") ? payload.get("afterSequence").asLong(0) : 0;
        int limit = payload.has("limit") ? payload.get("limit").asInt(defaultHistoryLimit) : defaultHistoryLimit;
        if (limit < 1 || limit > maxHistoryLimit) {
            return error(requestId, ProtocolErrorCodes.VALIDATION_ERROR,
                    "History limit must be between 1 and " + maxHistoryLimit);
        }
        var result = chatService.fetchHistory(roomId, userId, after, limit);
        return serverEnvelope(requestId, "HISTORY_RESPONSE", result);
    }

    private String resume(String requestId, long userId, JsonNode payload) {
        long roomId = requiredLong(payload, "roomId");
        rejectIfPresent(payload, "userId", userId);
        long lastSeen = payload.has("lastSeenSequence") ? payload.get("lastSeenSequence").asLong(0) : 0;
        int limit = payload.has("limit") ? payload.get("limit").asInt(defaultHistoryLimit) : defaultHistoryLimit;
        if (limit < 1 || limit > maxHistoryLimit) {
            return error(requestId, ProtocolErrorCodes.VALIDATION_ERROR,
                    "History limit must be between 1 and " + maxHistoryLimit);
        }
        var result = chatService.resume(roomId, userId, lastSeen, limit);
        return serverEnvelope(requestId, "HISTORY_RESPONSE", result);
    }

    private void rejectIfPresent(JsonNode payload, String field, long authenticatedUserId) {
        if (payload.has(field) && payload.get(field).canConvertToLong()
                && payload.get(field).asLong() != authenticatedUserId) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    ProtocolErrorCodes.VALIDATION_ERROR,
                    "Client supplied " + field + " does not match authenticated identity");
        }
    }

    private long requiredLong(JsonNode payload, String field) {
        if (!payload.has(field) || !payload.get(field).canConvertToLong()) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    ProtocolErrorCodes.VALIDATION_ERROR, field + " is required");
        }
        long value = payload.get(field).asLong();
        if (value <= 0) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    ProtocolErrorCodes.VALIDATION_ERROR, field + " must be positive");
        }
        return value;
    }

    private String requiredText(JsonNode payload, String field) {
        if (!payload.has(field) || !payload.get(field).isTextual()
                || payload.get(field).asText().isBlank()) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    ProtocolErrorCodes.VALIDATION_ERROR, field + " is required");
        }
        return payload.get(field).asText();
    }

    private Object chatServiceToPayload(com.chatserver.models.protocol.MessageAckPayload ack) {
        return new com.chatserver.models.protocol.ChatMessagePayload(
                ack.messageId(),
                ack.roomId(),
                ack.senderId(),
                ack.clientMessageId(),
                ack.sequenceNumber(),
                null,
                java.time.Instant.now()
        );
    }

    private String serverEnvelope(String requestId, String type, Object payload) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            if (requestId != null) {
                root.put("requestId", requestId);
            }
            root.put("type", type);
            root.set("payload", objectMapper.valueToTree(payload));
            return objectMapper.writeValueAsString(root);
        } catch (Exception ex) {
            return error(requestId, ProtocolErrorCodes.INTERNAL_ERROR, "Internal server error");
        }
    }

    private String error(String requestId, String code, String message) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            if (requestId != null) {
                root.put("requestId", requestId);
            }
            root.put("type", "ERROR");
            ObjectNode payload = root.putObject("payload");
            payload.put("code", code);
            payload.put("message", message);
            return objectMapper.writeValueAsString(root);
        } catch (Exception ex) {
            return "{\"type\":\"ERROR\",\"payload\":{\"code\":\"INTERNAL_ERROR\",\"message\":\"Internal server error\"}}";
        }
    }
}
