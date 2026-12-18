package com.chatserver.services;

import com.chatserver.exception.BadRequestException;
import com.chatserver.models.Room;
import com.chatserver.models.RoomMember;
import com.chatserver.models.RoomMemberId;
import com.chatserver.repositories.MessageRepository;
import com.chatserver.repositories.RoomCounterRepository;
import com.chatserver.repositories.RoomMemberRepository;
import com.chatserver.repositories.RoomRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChatServiceAuthorizationTest {

    private final RoomRepository roomRepository = mock(RoomRepository.class);
    private final RoomMemberRepository roomMemberRepository = mock(RoomMemberRepository.class);
    private final RoomCounterRepository roomCounterRepository = mock(RoomCounterRepository.class);
    private final MessageRepository messageRepository = mock(MessageRepository.class);
    private final AuthTokenService authTokenService = new AuthTokenService("test-secret");
    private final ChatService service = new ChatService(
            roomRepository,
            roomMemberRepository,
            roomCounterRepository,
            messageRepository,
            authTokenService
    );

    @Test
    void nonMembersCannotSendMessages() {
        when(roomRepository.existsById(9L)).thenReturn(true);
        when(roomMemberRepository.existsById(new RoomMemberId(42L, 9L))).thenReturn(false);

        assertThrows(BadRequestException.class,
                () -> service.sendMessage(9L, 42L, UUID.randomUUID(), "hello"));

        verify(messageRepository, never()).save(any());
        verify(roomCounterRepository, never()).save(any());
    }

    @Test
    void nonMembersCannotReadHistoryOrResume() {
        when(roomMemberRepository.existsById(new RoomMemberId(42L, 9L))).thenReturn(false);

        assertThrows(BadRequestException.class, () -> service.fetchHistory(9L, 42L, 0, 50));
        assertThrows(BadRequestException.class, () -> service.resume(9L, 42L, 0, 50));

        verify(messageRepository, never()).findByRoomIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
                any(), any(Long.class), any());
    }

    @Test
    void usersMustProvideTheRoomPasswordBeforeBecomingMembers() {
        String passwordHash = authTokenService.hashPassword("room-secret");
        when(roomRepository.findById(9L))
                .thenReturn(Optional.of(new Room("private", 1L, passwordHash)));

        assertThrows(BadRequestException.class, () -> service.joinRoom(9L, 42L, "wrong-password"));

        verify(roomMemberRepository, never()).save(any(RoomMember.class));
    }
}
