package com.chatserver.handlers;

import com.chatserver.services.AuthTokenService;
import com.chatserver.services.ProtocolService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private final ProtocolService protocolService;
    private final AuthTokenService authTokenService;
    private final ObjectMapper objectMapper;
    private final Map<Long, Map<String, WebSocketSession>> roomSessions = new ConcurrentHashMap<>();

    @Autowired
    public ChatWebSocketHandler(ProtocolService protocolService, AuthTokenService authTokenService) {
        this(protocolService, authTokenService, new ObjectMapper());
    }

    public ChatWebSocketHandler(ProtocolService protocolService) {
        this(protocolService, new AuthTokenService(), new ObjectMapper());
    }

    public ChatWebSocketHandler(ProtocolService protocolService,
                                AuthTokenService authTokenService,
                                ObjectMapper objectMapper) {
        this.protocolService = protocolService;
        this.authTokenService = authTokenService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Long userId = getAuthenticatedUserId(session);
        if (userId == null) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Authentication required"));
            return;
        }
        session.getAttributes().put("userId", userId);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        Long userId = getAuthenticatedUserId(session);
        if (userId == null) {
            send(session, "{\"type\":\"ERROR\",\"payload\":{\"code\":\"UNAUTHORIZED\",\"message\":\"Authentication required\"}}");
            return;
        }
        String response = protocolService.process(userId, message.getPayload());
        send(session, response);
        subscribeAndBroadcast(session, response);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        roomSessions.values().forEach(sessions -> sessions.remove(session.getId()));
    }

    public void broadcast(long roomId, String json) {
        Map<String, WebSocketSession> sessions = roomSessions.get(roomId);
        if (sessions == null) {
            return;
        }
        sessions.values().forEach(session -> {
            if (session.isOpen()) {
                try {
                    session.sendMessage(new TextMessage(json));
                } catch (IOException ignored) {
                }
            }
        });
    }

    private void subscribeAndBroadcast(WebSocketSession session, String response) {
        try {
            JsonNode root = objectMapper.readTree(response);
            String type = root.has("type") ? root.get("type").asText("") : "";
            JsonNode payload = root.get("payload");
            if ("MESSAGE_ACK".equals(type) && payload != null) {
                long roomId = payload.has("roomId") ? payload.get("roomId").asLong() : -1;
                if (roomId > 0) {
                    roomSessions.computeIfAbsent(roomId, ignored -> new ConcurrentHashMap<>())
                            .put(session.getId(), session);
                    ObjectMapper mapper = objectMapper;
                    com.fasterxml.jackson.databind.node.ObjectNode broadcast =
                            mapper.createObjectNode();
                    broadcast.set("payload", payload.deepCopy());
                    broadcast.put("type", "NEW_MESSAGE");
                    broadcast(roomId, broadcast.toString());
                }
                return;
            }
            if (!"NEW_MESSAGE".equals(type) || payload == null) {
                if ("JOIN_SUCCESS".equals(type) && payload != null && payload.has("roomId")) {
                    long roomId = payload.get("roomId").asLong();
                    roomSessions.computeIfAbsent(roomId, ignored -> new ConcurrentHashMap<>())
                            .put(session.getId(), session);
                }
                return;
            }
            long roomId = payload.has("roomId") ? payload.get("roomId").asLong() : -1;
            if (roomId > 0) {
                roomSessions.computeIfAbsent(roomId, ignored -> new ConcurrentHashMap<>())
                        .put(session.getId(), session);
                broadcast(roomId, response);
            }
        } catch (Exception ignored) {
        }
    }

    private Long getAuthenticatedUserId(WebSocketSession session) {
        Object attribute = session.getAttributes().get("userId");
        if (attribute instanceof Number number) {
            return number.longValue();
        }
        if (session.getPrincipal() != null) {
            try {
                return Long.valueOf(session.getPrincipal().getName());
            } catch (NumberFormatException ignored) {
            }
        }
        Long headerUserId = authTokenService.extractPrincipal(
                session.getHandshakeHeaders(),
                session.getUri(),
                session.getPrincipal()
        );
        return headerUserId;
    }

    private void send(WebSocketSession session, String json) throws IOException {
        if (session.isOpen()) {
            session.sendMessage(new TextMessage(json));
        }
    }
}
