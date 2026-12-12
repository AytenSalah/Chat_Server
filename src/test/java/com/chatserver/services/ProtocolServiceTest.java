package com.chatserver.services;

import com.chatserver.models.protocol.MessageAckPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProtocolServiceTest {

    private final ChatService chatService = mock(ChatService.class);
    private final ProtocolService service =
            new ProtocolService(chatService, new ObjectMapper());

    @Test
    void rejectsOversizedContentBeforeCallingChatService() {
        String uuid = UUID.randomUUID().toString();
        String json = "{\"requestId\":\"r1\",\"type\":\"SEND_MESSAGE\",\"payload\":{\"roomId\":1,\"senderId\":7,\"clientMessageId\":\""
                + uuid + "\",\"content\":\"" + "x".repeat(4001) + "\"}}";

        String response = service.process(7, json);

        assertTrue(response.contains("VALIDATION_ERROR"));
    }

    @Test
    void sendsStoredMessageAndReturnsAck() {
        UUID uuid = UUID.randomUUID();
        when(chatService.sendMessage(eq(1L), eq(7L), eq(uuid), eq("hello")))
                .thenReturn(new MessageAckPayload(10L, 1L, 7L, uuid, 3L));
        String json = "{\"requestId\":\"r2\",\"type\":\"SEND_MESSAGE\",\"payload\":{\"roomId\":1,\"senderId\":7,\"clientMessageId\":\""
                + uuid + "\",\"content\":\"hello\"}}";

        String response = service.process(7, json);

        assertTrue(response.contains("\"type\":\"MESSAGE_ACK\""));
        assertTrue(response.contains("\"requestId\":\"r2\""));
    }

    @Test
    void rejectsClientSuppliedSenderIdentityMismatch() {
        String json = "{\"type\":\"SEND_MESSAGE\",\"payload\":{\"roomId\":1,\"senderId\":8,\"clientMessageId\":\""
                + UUID.randomUUID() + "\",\"content\":\"hello\"}}";

        String response = service.process(7, json);

        assertTrue(response.contains("VALIDATION_ERROR"));
    }
}
