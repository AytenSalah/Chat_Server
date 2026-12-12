package com.chatserver.configuration;

import com.chatserver.handlers.ChatWebSocketHandler;
import com.chatserver.handlers.UserPrincipalHandshakeHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final ChatWebSocketHandler chatWebSocketHandler;
    private final UserPrincipalHandshakeHandler handshakeHandler;

    public WebSocketConfig(ChatWebSocketHandler chatWebSocketHandler,
                           UserPrincipalHandshakeHandler handshakeHandler) {
        this.chatWebSocketHandler = chatWebSocketHandler;
        this.handshakeHandler = handshakeHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(chatWebSocketHandler, "/ws")
                .setAllowedOrigins("*")
                .setHandshakeHandler(handshakeHandler);
    }
}
