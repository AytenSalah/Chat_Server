package com.chatserver.handlers;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebSocketSessionManagerTest {

    private final WebSocketSessionManager manager = new WebSocketSessionManager();

    @Test
    void registersMultipleClientsAndRoutesUserMessagesToOnlyThatIdentity() throws Exception {
        WebSocketSession userOneSession = openSession("session-1");
        WebSocketSession userTwoSession = openSession("session-2");
        WebSocketSession secondUserOneSession = openSession("session-3");

        manager.register(userOneSession, 10);
        manager.register(userTwoSession, 20);
        manager.register(secondUserOneSession, 10);

        assertEquals(Map.of("session-1", 10L, "session-2", 20L, "session-3", 10L),
                manager.getActiveSessions());
        assertEquals(2, manager.sendToUser(10, "private"));

        verify(userOneSession).sendMessage(any(TextMessage.class));
        verify(secondUserOneSession).sendMessage(any(TextMessage.class));
        verify(userTwoSession, never()).sendMessage(any(TextMessage.class));
    }

    @Test
    void roomBroadcastOnlyReachesRoomMembersAndRemovalCleansIndexes() throws Exception {
        WebSocketSession roomMember = openSession("member");
        WebSocketSession otherClient = openSession("other");
        manager.register(roomMember, 10);
        manager.register(otherClient, 20);
        assertTrue(manager.addToRoom("member", 5));

        assertEquals(1, manager.broadcastToRoom(5, "room update"));
        verify(roomMember).sendMessage(any(TextMessage.class));
        verify(otherClient, never()).sendMessage(any(TextMessage.class));

        assertTrue(manager.removeSession("member"));
        assertFalse(manager.removeSession("member"));
        assertEquals(Map.of("other", 20L), manager.getActiveSessions());
        assertEquals(0, manager.broadcastToRoom(5, "stale room"));
    }

    @Test
    void unsubscribesOnlyTheSelectedSessionFromARoom() throws Exception {
        WebSocketSession unsubscribed = openSession("unsubscribed");
        WebSocketSession stillSubscribed = openSession("still-subscribed");
        manager.register(unsubscribed, 10);
        manager.register(stillSubscribed, 20);
        manager.addToRoom("unsubscribed", 5);
        manager.addToRoom("still-subscribed", 5);

        assertTrue(manager.removeFromRoom("unsubscribed", 5));

        assertEquals(1, manager.broadcastToRoom(5, "room update"));
        verify(unsubscribed, never()).sendMessage(any(TextMessage.class));
        verify(stillSubscribed).sendMessage(any(TextMessage.class));
        assertFalse(manager.removeFromRoom("unsubscribed", 5));
    }

    @Test
    void removesSessionsThatFailDuringSend() throws Exception {
        WebSocketSession failingSession = openSession("failed");
        doThrow(new IOException("socket closed"))
                .when(failingSession).sendMessage(any(TextMessage.class));
        manager.register(failingSession, 10);

        assertEquals(0, manager.sendToUser(10, "message"));
        assertTrue(manager.getActiveSessions().isEmpty());
    }

    @Test
    void doesNotRegisterClosedSessions() {
        WebSocketSession closedSession = mock(WebSocketSession.class);
        when(closedSession.getId()).thenReturn("closed");
        when(closedSession.isOpen()).thenReturn(false);

        assertFalse(manager.register(closedSession, 10));
        assertTrue(manager.getActiveSessions().isEmpty());
    }

    private WebSocketSession openSession(String id) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        return session;
    }
}
