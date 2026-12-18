package com.chatserver.services;

import com.chatserver.exception.ApiException;
import com.chatserver.models.protocol.ClientMessageType;
import com.chatserver.models.protocol.ProtocolErrorCodes;
import com.chatserver.models.protocol.ServerMessageType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
public class ProtocolService {

    private static final Logger logger = LoggerFactory.getLogger(ProtocolService.class);

    private final ChatService chatService;
    private final ObjectMapper objectMapper;
    private final int maxContentLength;
    private final int maxHistoryLimit;
    private final int defaultHistoryLimit;

    @Autowired
    public ProtocolService(ChatService chatService,
                           ObjectMapper objectMapper,
                           @Value("${chat.protocol.max-content-length:4000}") int maxContentLength,
                           @Value("${chat.protocol.default-history-limit:50}") int defaultHistoryLimit,
                           @Value("${chat.protocol.max-history-limit:100}") int maxHistoryLimit) {
        if (maxContentLength < 1 || defaultHistoryLimit < 1
                || maxHistoryLimit < defaultHistoryLimit) {
            throw new IllegalArgumentException("Invalid chat protocol limits");
        }
        this.chatService = chatService;
        this.objectMapper = objectMapper;
        this.maxContentLength = maxContentLength;
        this.defaultHistoryLimit = defaultHistoryLimit;
        this.maxHistoryLimit = maxHistoryLimit;
    }

    public ProtocolService(ChatService chatService, ObjectMapper objectMapper) {
        this(chatService, objectMapper, 4000, 50, 100);
    }

    public String process(long authenticatedUserId, String json) {
        JsonNode root;
        String requestId = null;
        try {
            root = objectMapper.readTree(json);
            if (root == null || !root.isObject()) {
                return error(null, ProtocolErrorCodes.INVALID_JSON, "Invalid JSON");
            }
            if (root.has("requestId")) {
                JsonNode requestIdNode = root.get("requestId");
                if (!requestIdNode.isTextual() || requestIdNode.asText().isBlank()
                        || requestIdNode.asText().length() > 128) {
                    return error(null, ProtocolErrorCodes.VALIDATION_ERROR,
                            "requestId must be a non-empty string of at most 128 characters");
                }
                requestId = requestIdNode.asText();
            }
            if (!root.has("type") || !root.get("type").isTextual()) {
                return error(requestId, ProtocolErrorCodes.VALIDATION_ERROR,
                        "type must be a string");
            }
            ClientMessageType type;
            try {
                type = ClientMessageType.valueOf(root.get("type").asText());
            } catch (IllegalArgumentException ex) {
                return error(requestId, ProtocolErrorCodes.UNKNOWN_TYPE, "Unknown message type");
            }
            JsonNode payload = root.get("payload");
            if (payload == null || !payload.isObject()) {
                return error(requestId, ProtocolErrorCodes.VALIDATION_ERROR, "Payload must be an object");
            }
            return switch (type) {
                case JOIN_ROOM -> joinRoom(requestId, authenticatedUserId, payload);
                case UNSUBSCRIBE_ROOM -> unsubscribeRoom(requestId, authenticatedUserId, payload);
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
            logger.error("Unexpected failure processing WebSocket message for user {}", authenticatedUserId, ex);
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
        JsonNode passwordNode = payload.get("password");
        if (passwordNode != null && !passwordNode.isTextual()) {
            return error(requestId, ProtocolErrorCodes.VALIDATION_ERROR,
                    "password must be a string");
        }
        String password = passwordNode == null ? "" : passwordNode.asText();
        var result = chatService.joinRoom(roomId, userId, password);
        return serverEnvelope(requestId, ServerMessageType.JOIN_SUCCESS, result);
    }

    private String unsubscribeRoom(String requestId, long userId, JsonNode payload) {
        long roomId = requiredLong(payload, "roomId");
        rejectIfPresent(payload, "userId", userId);
        chatService.validateMembership(roomId, userId);
        return serverEnvelope(requestId, ServerMessageType.UNSUBSCRIBE_SUCCESS,
                Map.of("roomId", roomId));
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
        return serverEnvelope(requestId, ServerMessageType.MESSAGE_ACK, result);
    }

    private String fetchHistory(String requestId, long userId, JsonNode payload) {
        long roomId = requiredLong(payload, "roomId");
        rejectIfPresent(payload, "userId", userId);
        long after = optionalNonNegativeLong(payload, "afterSequence", 0);
        int limit = optionalLimit(payload);
        if (limit < 1 || limit > maxHistoryLimit) {
            return error(requestId, ProtocolErrorCodes.VALIDATION_ERROR,
                    "History limit must be between 1 and " + maxHistoryLimit);
        }
        var result = chatService.fetchHistory(roomId, userId, after, limit);
        return serverEnvelope(requestId, ServerMessageType.HISTORY_RESPONSE, result);
    }

    private String resume(String requestId, long userId, JsonNode payload) {
        long roomId = requiredLong(payload, "roomId");
        rejectIfPresent(payload, "userId", userId);
        long lastSeen = optionalNonNegativeLong(payload, "lastSeenSequence", 0);
        int limit = optionalLimit(payload);
        if (limit < 1 || limit > maxHistoryLimit) {
            return error(requestId, ProtocolErrorCodes.VALIDATION_ERROR,
                    "History limit must be between 1 and " + maxHistoryLimit);
        }
        var result = chatService.resume(roomId, userId, lastSeen, limit);
        return serverEnvelope(requestId, ServerMessageType.HISTORY_RESPONSE, result);
    }

    private void rejectIfPresent(JsonNode payload, String field, long authenticatedUserId) {
        if (payload.has(field) && (!payload.get(field).isIntegralNumber()
                || !payload.get(field).canConvertToLong()
                || payload.get(field).asLong() != authenticatedUserId)) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    ProtocolErrorCodes.VALIDATION_ERROR,
                    "Client supplied " + field + " does not match authenticated identity");
        }
    }

    private long requiredLong(JsonNode payload, String field) {
        if (!payload.has(field) || !payload.get(field).isIntegralNumber()
                || !payload.get(field).canConvertToLong()) {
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

    private long optionalNonNegativeLong(JsonNode payload, String field, long defaultValue) {
        if (!payload.has(field)) {
            return defaultValue;
        }
        JsonNode value = payload.get(field);
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.asLong() < 0) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    ProtocolErrorCodes.VALIDATION_ERROR, field + " must be a non-negative integer");
        }
        return value.asLong();
    }

    private int optionalLimit(JsonNode payload) {
        if (!payload.has("limit")) {
            return defaultHistoryLimit;
        }
        JsonNode value = payload.get("limit");
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    ProtocolErrorCodes.VALIDATION_ERROR, "limit must be an integer");
        }
        return value.asInt();
    }

    private String requiredText(JsonNode payload, String field) {
        if (!payload.has(field) || !payload.get(field).isTextual()
                || payload.get(field).asText().isBlank()) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    ProtocolErrorCodes.VALIDATION_ERROR, field + " is required");
        }
        return payload.get(field).asText();
    }

    private String serverEnvelope(String requestId, ServerMessageType type, Object payload) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            if (requestId != null) {
                root.put("requestId", requestId);
            }
            root.put("type", type.name());
            root.set("payload", objectMapper.valueToTree(payload));
            return objectMapper.writeValueAsString(root);
        } catch (Exception ex) {
            logger.error("Unable to serialize WebSocket response of type {}", type, ex);
            return error(requestId, ProtocolErrorCodes.INTERNAL_ERROR, "Internal server error");
        }
    }

    private String error(String requestId, String code, String message) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            if (requestId != null) {
                root.put("requestId", requestId);
            }
            root.put("type", ServerMessageType.ERROR.name());
            ObjectNode payload = root.putObject("payload");
            payload.put("code", code);
            payload.put("message", message);
            return objectMapper.writeValueAsString(root);
        } catch (Exception ex) {
            logger.error("Unable to serialize WebSocket error response", ex);
            return "{\"type\":\"ERROR\",\"payload\":{\"code\":\"INTERNAL_ERROR\",\"message\":\"Internal server error\"}}";
        }
    }
}
