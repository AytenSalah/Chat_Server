package com.chatserver.handlers;

import com.chatserver.services.AuthTokenService;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

import java.security.Principal;
import java.util.Map;

@Component
public class UserPrincipalHandshakeHandler extends DefaultHandshakeHandler {

    private final AuthTokenService authTokenService;

    public UserPrincipalHandshakeHandler(AuthTokenService authTokenService) {
        this.authTokenService = authTokenService;
    }

    @Override
    protected Principal determineUser(ServerHttpRequest request,
                                      WebSocketHandler wsHandler,
                                      Map<String, Object> attributes) {
        Principal existing = super.determineUser(request, wsHandler, attributes);
        Long userId = authTokenService.extractPrincipal(
                request.getHeaders(),
                request.getURI(),
                existing
        );
        if (userId == null) {
            return null;
        }
        return () -> String.valueOf(userId);
    }
}
