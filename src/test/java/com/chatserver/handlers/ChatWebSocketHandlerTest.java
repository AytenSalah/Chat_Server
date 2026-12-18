package com.chatserver.handlers;

import com.chatserver.services.AuthTokenService;
import com.chatserver.services.ProtocolService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.mockito.ArgumentCaptor;

import java.security.Principal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChatWebSocketHandlerTest {

    @Test
    void registersAuthenticatedConnectionAndRemovesItWhenDisconnected() throws Exception {
        ProtocolService protocolService = mock(ProtocolService.class);
        WebSocketSessionManager sessionManager = new WebSocketSessionManager();
        ChatWebSocketHandler handler = new ChatWebSocketHandler(
                protocolService,
                new AuthTokenService("test-secret"),
                new ObjectMapper(),
                sessionManager
        );
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        Principal principal = () -> "42";
        when(session.getId()).thenReturn("client-42");
        when(session.isOpen()).thenReturn(true);
        when(session.getAttributes()).thenReturn(attributes);
        when(session.getPrincipal()).thenReturn(principal);

        handler.afterConnectionEstablished(session);

        assertEquals(Map.of("client-42", 42L), handler.getActiveSessions());
        assertEquals(42L, attributes.get("userId"));

        handler.afterConnectionClosed(session, CloseStatus.NORMAL);

        assertTrue(handler.getActiveSessions().isEmpty());
        verify(session).getPrincipal();
    }

    @Test
    void rejectsConnectionsWithoutAuthenticatedIdentity() throws Exception {
        ProtocolService protocolService = mock(ProtocolService.class);
        WebSocketSessionManager sessionManager = new WebSocketSessionManager();
        ChatWebSocketHandler handler = new ChatWebSocketHandler(
                protocolService,
                new AuthTokenService("test-secret"),
                new ObjectMapper(),
                sessionManager
        );
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn("anonymous");
        when(session.isOpen()).thenReturn(true);
        when(session.getAttributes()).thenReturn(new HashMap<>());
        when(session.getHandshakeHeaders()).thenReturn(null);
        when(session.getUri()).thenReturn(null);
        when(session.getPrincipal()).thenReturn(null);

        handler.afterConnectionEstablished(session);

        verify(session).close(CloseStatus.POLICY_VIOLATION.withReason("Authentication required"));
        assertTrue(handler.getActiveSessions().isEmpty());
    }

    @Test
    void broadcastsCompleteNewMessagesButNotDuplicateRetries() throws Exception {
        ProtocolService protocolService = mock(ProtocolService.class);
        WebSocketSessionManager sessionManager = new WebSocketSessionManager();
        ChatWebSocketHandler handler = new ChatWebSocketHandler(
                protocolService,
                new AuthTokenService("test-secret"),
                new ObjectMapper(),
                sessionManager
        );
        WebSocketSession sender = openSession("sender", "1");
        WebSocketSession recipient = openSession("recipient", "2");
        handler.afterConnectionEstablished(sender);
        handler.afterConnectionEstablished(recipient);
        sessionManager.addToRoom("recipient", 9);

        String ack = "{\"type\":\"MESSAGE_ACK\",\"payload\":{\"messageId\":3,\"roomId\":9,"
                + "\"senderId\":1,\"clientMessageId\":\"00000000-0000-0000-0000-000000000001\","
                + "\"sequenceNumber\":4,\"content\":\"hello\",\"createdAt\":\"2026-01-01T00:00:00Z\","
                + "\"duplicate\":false}}";
        when(protocolService.process(1, "send")).thenReturn(ack);
        handler.handleTextMessage(sender, new TextMessage("send"));

        ArgumentCaptor<TextMessage> eventCaptor = ArgumentCaptor.forClass(TextMessage.class);
        verify(recipient).sendMessage(eventCaptor.capture());
        String event = eventCaptor.getValue().getPayload();
        assertTrue(event.contains("\"type\":\"NEW_MESSAGE\""));
        assertTrue(event.contains("\"content\":\"hello\""));
        assertFalse(event.contains("\"duplicate\""));

        clearInvocations(recipient);
        when(protocolService.process(1, "retry"))
                .thenReturn(ack.replace("\"duplicate\":false", "\"duplicate\":true"));
        handler.handleTextMessage(sender, new TextMessage("retry"));
        verify(recipient, never()).sendMessage(any(TextMessage.class));
    }

    @Test
    void unsubscribeStopsRoomEventsForOnlyThatConnection() throws Exception {
        ProtocolService protocolService = mock(ProtocolService.class);
        WebSocketSessionManager sessionManager = new WebSocketSessionManager();
        ChatWebSocketHandler handler = new ChatWebSocketHandler(
                protocolService,
                new AuthTokenService("test-secret"),
                new ObjectMapper(),
                sessionManager
        );
        WebSocketSession firstConnection = openSession("first", "1");
        WebSocketSession secondConnection = openSession("second", "1");
        handler.afterConnectionEstablished(firstConnection);
        handler.afterConnectionEstablished(secondConnection);
        sessionManager.addToRoom("first", 9);
        sessionManager.addToRoom("second", 9);
        when(protocolService.process(1, "unsubscribe"))
                .thenReturn("{\"type\":\"UNSUBSCRIBE_SUCCESS\",\"payload\":{\"roomId\":9}}");

        handler.handleTextMessage(firstConnection, new TextMessage("unsubscribe"));
        when(protocolService.process(1, "send"))
                .thenReturn("{\"type\":\"MESSAGE_ACK\",\"payload\":{\"roomId\":9,\"duplicate\":false}}");
        handler.handleTextMessage(firstConnection, new TextMessage("send"));
        clearInvocations(firstConnection, secondConnection);

        assertEquals(1, handler.broadcastToRoom(9, "room event"));
        verify(firstConnection, never()).sendMessage(any(TextMessage.class));
        verify(secondConnection).sendMessage(any(TextMessage.class));
    }

    private WebSocketSession openSession(String id, String userId) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        when(session.getAttributes()).thenReturn(new HashMap<>());
        when(session.getPrincipal()).thenReturn((Principal) () -> userId);
        return session;
    }
}
