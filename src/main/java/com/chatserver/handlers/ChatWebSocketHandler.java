package com.chatserver.handlers;

import com.chatserver.services.AuthTokenService;
import com.chatserver.services.ProtocolService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.security.Principal;

@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketHandler.class);

    private final ProtocolService protocolService;
    private final AuthTokenService authTokenService;
    private final ObjectMapper objectMapper;
    private final WebSocketSessionManager sessionManager;

    @Autowired
    public ChatWebSocketHandler(ProtocolService protocolService,
                                AuthTokenService authTokenService,
                                ObjectMapper objectMapper,
                                WebSocketSessionManager sessionManager) {
        this.protocolService = protocolService;
        this.authTokenService = authTokenService;
        this.objectMapper = objectMapper;
        this.sessionManager = sessionManager;
    }

    public ChatWebSocketHandler(ProtocolService protocolService,
                                AuthTokenService authTokenService,
                                ObjectMapper objectMapper) {
        this(protocolService, authTokenService, objectMapper, new WebSocketSessionManager());
    }

    public ChatWebSocketHandler(ProtocolService protocolService, AuthTokenService authTokenService) {
        this(protocolService, authTokenService, new ObjectMapper());
    }

    public ChatWebSocketHandler(ProtocolService protocolService) {
        this(protocolService, new AuthTokenService(), new ObjectMapper());
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Long userId = getAuthenticatedUserId(session);
        if (userId == null || userId <= 0 || !sessionManager.register(session, userId)) {
            closeSession(session, CloseStatus.POLICY_VIOLATION.withReason("Authentication required"));
            return;
        }

        session.getAttributes().put("userId", userId);
        logger.info("WebSocket session {} connected for user {}", session.getId(), userId);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        Long userId = sessionManager.getUserId(session.getId());
        if (userId == null) {
            closeSession(session, CloseStatus.POLICY_VIOLATION.withReason("Session is not registered"));
            return;
        }

        String response = protocolService.process(userId, message.getPayload());
        sessionManager.sendToSession(session.getId(), response);
        updateRoomMembershipAndBroadcast(session.getId(), response);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        if (sessionManager.removeSession(session.getId())) {
            logger.info("WebSocket session {} disconnected: {}", session.getId(), status);
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        logger.warn("WebSocket transport error for session {}", session.getId(), exception);
        sessionManager.removeSession(session.getId());
        closeSession(session, CloseStatus.SERVER_ERROR);
    }

    public int sendToUser(long userId, String message) {
        return sessionManager.sendToUser(userId, message);
    }

    public int sendToSession(String sessionId, String message) {
        return sessionManager.sendToSession(sessionId, message);
    }

    public int broadcastToRoom(long roomId, String message) {
        return sessionManager.broadcastToRoom(roomId, message);
    }

    public java.util.Map<String, Long> getActiveSessions() {
        return sessionManager.getActiveSessions();
    }

    private void updateRoomMembershipAndBroadcast(String sessionId, String response) {
        JsonNode root;
        try {
            root = objectMapper.readTree(response);
        } catch (JsonProcessingException ex) {
            logger.warn("Protocol service returned invalid JSON for session {}", sessionId, ex);
            return;
        }
        if (root == null || !root.isObject()) {
            logger.warn("Protocol service returned an empty or non-object response for session {}", sessionId);
            return;
        }

        String type = root.path("type").asText();
        JsonNode payload = root.path("payload");
        if (!payload.isObject() || !payload.path("roomId").canConvertToLong()) {
            return;
        }

        long roomId = payload.path("roomId").asLong();
        if (roomId <= 0) {
            return;
        }

        if ("JOIN_SUCCESS".equals(type) || "HISTORY_RESPONSE".equals(type)) {
            if (!sessionManager.addToRoom(sessionId, roomId)) {
                return;
            }
        }

        if ("UNSUBSCRIBE_SUCCESS".equals(type)) {
            sessionManager.removeFromRoom(sessionId, roomId);
        } else if ("MESSAGE_ACK".equals(type)) {
            if (!payload.path("duplicate").asBoolean(false)) {
                broadcastNewMessage(roomId, payload);
            }
        } else if ("NEW_MESSAGE".equals(type)) {
            sessionManager.broadcastToRoom(roomId, response);
        }
    }

    private void broadcastNewMessage(long roomId, JsonNode payload) {
        ObjectNode event = objectMapper.createObjectNode();
        event.put("type", "NEW_MESSAGE");
        ObjectNode message = payload.deepCopy();
        message.remove("duplicate");
        event.set("payload", message);
        try {
            sessionManager.broadcastToRoom(roomId, objectMapper.writeValueAsString(event));
        } catch (JsonProcessingException ex) {
            logger.error("Unable to serialize broadcast for room {}", roomId, ex);
        }
    }

    private Long getAuthenticatedUserId(WebSocketSession session) {
        Object attribute = session.getAttributes().get("userId");
        if (attribute instanceof Number number) {
            return number.longValue();
        }
        Principal principal = session.getPrincipal();
        if (principal != null) {
            try {
                return Long.valueOf(principal.getName());
            } catch (NumberFormatException ex) {
                logger.warn("WebSocket session {} has a non-numeric principal", session.getId());
            }
        }
        return authTokenService.extractPrincipal(
                session.getHandshakeHeaders(),
                session.getUri(),
                principal
        );
    }

    private void closeSession(WebSocketSession session, CloseStatus status) {
        sessionManager.removeSession(session.getId());
        if (!session.isOpen()) {
            return;
        }
        try {
            session.close(status);
        } catch (IOException ex) {
            logger.warn("Failed to close WebSocket session {}", session.getId(), ex);
        }
    }
}
