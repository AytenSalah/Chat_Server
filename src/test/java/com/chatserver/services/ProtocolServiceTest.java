package com.chatserver.services;

import com.chatserver.models.protocol.MessageAckPayload;
import com.chatserver.exception.BadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProtocolServiceTest {

    private final ChatService chatService = mock(ChatService.class);
    private final ProtocolService service =
            new ProtocolService(chatService, new ObjectMapper().registerModule(new JavaTimeModule()));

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
                .thenReturn(new MessageAckPayload(
                        10L, 1L, 7L, uuid, 3L, "hello",
                        java.time.Instant.parse("2026-01-01T00:00:00Z"), false
                ));
        String json = "{\"requestId\":\"r2\",\"type\":\"SEND_MESSAGE\",\"payload\":{\"roomId\":1,\"senderId\":7,\"clientMessageId\":\""
                + uuid + "\",\"content\":\"hello\"}}";

        String response = service.process(7, json);

        assertTrue(response.contains("\"type\":\"MESSAGE_ACK\""));
        assertTrue(response.contains("\"requestId\":\"r2\""));
        assertTrue(response.contains("\"content\":\"hello\""));
        assertTrue(response.contains("\"duplicate\":false"));
    }

    @Test
    void rejectsMalformedNumbersInsteadOfCoercingThemToDefaults() throws Exception {
        String[] payloads = {
                "{\"roomId\":\"1\"}",
                "{\"roomId\":1,\"afterSequence\":\"not-a-number\"}",
                "{\"roomId\":1,\"limit\":2.5}"
        };
        String[] types = {"JOIN_ROOM", "FETCH_HISTORY", "RESUME"};

        for (int i = 0; i < payloads.length; i++) {
            String response = service.process(7,
                    "{\"type\":\"" + types[i] + "\",\"payload\":" + payloads[i] + "}");
            assertEquals("ERROR", new ObjectMapper().readTree(response).path("type").asText());
            assertTrue(response.contains("VALIDATION_ERROR"));
        }
    }

    @Test
    void rejectsNegativeRecoverySequenceAndNonObjectPayload() throws Exception {
        String negativeSequence = service.process(7,
                "{\"type\":\"RESUME\",\"payload\":{\"roomId\":1,\"lastSeenSequence\":-1}}");
        String nonObjectPayload = service.process(7,
                "{\"type\":\"FETCH_HISTORY\",\"payload\":[]}");

        assertEquals("ERROR", new ObjectMapper().readTree(negativeSequence).path("type").asText());
        assertEquals("ERROR", new ObjectMapper().readTree(nonObjectPayload).path("type").asText());
    }

    @Test
    void rejectsClientSuppliedSenderIdentityMismatch() {
        String json = "{\"type\":\"SEND_MESSAGE\",\"payload\":{\"roomId\":1,\"senderId\":8,\"clientMessageId\":\""
                + UUID.randomUUID() + "\",\"content\":\"hello\"}}";

        String response = service.process(7, json);

        assertTrue(response.contains("VALIDATION_ERROR"));
    }

    @Test
    void unsubscribesOnlyAfterVerifyingRoomMembership() throws Exception {
        String response = service.process(7,
                "{\"requestId\":\"u1\",\"type\":\"UNSUBSCRIBE_ROOM\",\"payload\":{\"roomId\":9}}");

        assertEquals("UNSUBSCRIBE_SUCCESS", new ObjectMapper().readTree(response).path("type").asText());
        assertEquals(9, new ObjectMapper().readTree(response).path("payload").path("roomId").asLong());
        verify(chatService).validateMembership(9, 7);
    }

    @Test
    void rejectsUnsubscribeWhenUserIsNotAMember() {
        doThrow(new BadRequestException("User is not a member of the room"))
                .when(chatService).validateMembership(9, 7);

        String response = service.process(7,
                "{\"type\":\"UNSUBSCRIBE_ROOM\",\"payload\":{\"roomId\":9}}");

        assertTrue(response.contains("\"type\":\"ERROR\""));
        assertTrue(response.contains("\"code\":\"BAD_REQUEST\""));
    }
}
