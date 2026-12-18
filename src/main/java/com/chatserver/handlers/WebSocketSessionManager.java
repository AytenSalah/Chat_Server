package com.chatserver.handlers;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.SessionLimitExceededException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Component
public class WebSocketSessionManager {

    private static final Logger logger = LoggerFactory.getLogger(WebSocketSessionManager.class);
    private static final int SEND_TIME_LIMIT_MILLIS = 10_000;
    private static final int BUFFER_SIZE_LIMIT_BYTES = 512 * 1024;

    private final Map<String, ActiveSession> sessionsById = new HashMap<>();
    private final Map<Long, Set<String>> sessionIdsByUser = new HashMap<>();
    private final Map<Long, Set<String>> sessionIdsByRoom = new HashMap<>();

    public synchronized boolean register(WebSocketSession session, long userId) {
        Objects.requireNonNull(session, "session");
        if (userId <= 0) {
            throw new IllegalArgumentException("userId must be positive");
        }
        if (!session.isOpen()) {
            return false;
        }

        String sessionId = Objects.requireNonNull(session.getId(), "session id");
        removeSessionLocked(sessionId);

        WebSocketSession safeSession = session instanceof ConcurrentWebSocketSessionDecorator
                ? session
                : new ConcurrentWebSocketSessionDecorator(
                        session,
                        SEND_TIME_LIMIT_MILLIS,
                        BUFFER_SIZE_LIMIT_BYTES
                );
        sessionsById.put(sessionId, new ActiveSession(userId, safeSession));
        sessionIdsByUser.computeIfAbsent(userId, ignored -> new HashSet<>()).add(sessionId);
        return true;
    }

    public synchronized boolean addToRoom(String sessionId, long roomId) {
        if (roomId <= 0) {
            throw new IllegalArgumentException("roomId must be positive");
        }

        ActiveSession activeSession = sessionsById.get(sessionId);
        if (activeSession == null) {
            return false;
        }
        if (!activeSession.session.isOpen()) {
            removeSessionLocked(sessionId);
            return false;
        }

        if (activeSession.roomIds.add(roomId)) {
            sessionIdsByRoom.computeIfAbsent(roomId, ignored -> new HashSet<>()).add(sessionId);
        }
        return true;
    }

    public synchronized boolean removeFromRoom(String sessionId, long roomId) {
        if (roomId <= 0) {
            throw new IllegalArgumentException("roomId must be positive");
        }

        ActiveSession activeSession = sessionsById.get(sessionId);
        if (activeSession == null) {
            return false;
        }
        if (!activeSession.session.isOpen()) {
            removeSessionLocked(sessionId);
            return false;
        }
        if (!activeSession.roomIds.remove(roomId)) {
            return false;
        }

        removeFromIndex(sessionIdsByRoom, roomId, sessionId);
        return true;
    }

    public synchronized boolean removeSession(String sessionId) {
        return removeSessionLocked(sessionId);
    }

    public int sendToSession(String sessionId, String payload) {
        ActiveSession activeSession = activeSession(sessionId);
        return activeSession != null && sendSafely(activeSession, payload) ? 1 : 0;
    }

    public int sendToUser(long userId, String payload) {
        List<ActiveSession> activeSessions = activeSessionsFor(sessionIdsByUser, userId);
        int sent = 0;
        for (ActiveSession activeSession : activeSessions) {
            if (sendSafely(activeSession, payload)) {
                sent++;
            }
        }
        return sent;
    }

    public int broadcastToRoom(long roomId, String payload) {
        List<ActiveSession> activeSessions = activeSessionsFor(sessionIdsByRoom, roomId);
        int sent = 0;
        for (ActiveSession activeSession : activeSessions) {
            if (sendSafely(activeSession, payload)) {
                sent++;
            }
        }
        return sent;
    }

    public synchronized Long getUserId(String sessionId) {
        ActiveSession activeSession = sessionsById.get(sessionId);
        if (activeSession == null) {
            return null;
        }
        if (!activeSession.session.isOpen()) {
            removeSessionLocked(sessionId);
            return null;
        }
        return activeSession.userId;
    }

    public synchronized Map<String, Long> getActiveSessions() {
        removeClosedSessionsLocked();
        Map<String, Long> snapshot = new HashMap<>();
        sessionsById.forEach((sessionId, activeSession) ->
                snapshot.put(sessionId, activeSession.userId));
        return Map.copyOf(snapshot);
    }

    private ActiveSession activeSession(String sessionId) {
        synchronized (this) {
            ActiveSession activeSession = sessionsById.get(sessionId);
            if (activeSession != null && !activeSession.session.isOpen()) {
                removeSessionLocked(sessionId);
                return null;
            }
            return activeSession;
        }
    }

    private List<ActiveSession> activeSessionsFor(Map<Long, Set<String>> index, long key) {
        synchronized (this) {
            removeClosedSessionsLocked();
            Set<String> sessionIds = index.get(key);
            if (sessionIds == null || sessionIds.isEmpty()) {
                return List.of();
            }

            List<ActiveSession> activeSessions = new ArrayList<>(sessionIds.size());
            for (String sessionId : sessionIds) {
                ActiveSession activeSession = sessionsById.get(sessionId);
                if (activeSession != null) {
                    activeSessions.add(activeSession);
                }
            }
            return activeSessions;
        }
    }

    private boolean sendSafely(ActiveSession activeSession, String payload) {
        WebSocketSession session = activeSession.session;
        if (!session.isOpen()) {
            removeSession(session.getId());
            return false;
        }

        try {
            session.sendMessage(new TextMessage(payload));
            return true;
        } catch (IOException | SessionLimitExceededException ex) {
            logger.warn("Failed to send to WebSocket session {}; closing and removing it",
                    session.getId(), ex);
            closeSession(session, CloseStatus.SERVER_ERROR);
            removeSession(session.getId());
            return false;
        }
    }

    private void closeSession(WebSocketSession session, CloseStatus status) {
        if (!session.isOpen()) {
            return;
        }
        try {
            session.close(status);
        } catch (IOException ex) {
            logger.warn("Failed to close WebSocket session {}", session.getId(), ex);
        }
    }

    private synchronized void removeClosedSessionsLocked() {
        List<String> closedSessionIds = sessionsById.entrySet().stream()
                .filter(entry -> !entry.getValue().session.isOpen())
                .map(Map.Entry::getKey)
                .toList();
        closedSessionIds.forEach(this::removeSessionLocked);
    }

    private boolean removeSessionLocked(String sessionId) {
        ActiveSession removed = sessionsById.remove(sessionId);
        if (removed == null) {
            return false;
        }

        removeFromIndex(sessionIdsByUser, removed.userId, sessionId);
        for (long roomId : removed.roomIds) {
            removeFromIndex(sessionIdsByRoom, roomId, sessionId);
        }
        return true;
    }

    private void removeFromIndex(Map<Long, Set<String>> index, long key, String sessionId) {
        Set<String> sessionIds = index.get(key);
        if (sessionIds != null && sessionIds.remove(sessionId) && sessionIds.isEmpty()) {
            index.remove(key);
        }
    }

    private static final class ActiveSession {
        private final long userId;
        private final WebSocketSession session;
        private final Set<Long> roomIds = new HashSet<>();

        private ActiveSession(long userId, WebSocketSession session) {
            this.userId = userId;
            this.session = session;
        }
    }
}
