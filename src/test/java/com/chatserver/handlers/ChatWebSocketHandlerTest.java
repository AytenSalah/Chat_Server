package com.chatserver.handlers;

import com.chatserver.services.AuthTokenService;
import com.chatserver.services.ProtocolService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.security.Principal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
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
}
