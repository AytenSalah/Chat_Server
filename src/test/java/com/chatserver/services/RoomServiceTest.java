package com.chatserver.services;

import com.chatserver.exception.ResourceNotFoundException;
import com.chatserver.models.Room;
import com.chatserver.models.RoomMember;
import com.chatserver.repositories.RoomMemberRepository;
import com.chatserver.repositories.RoomRepository;
import com.chatserver.repositories.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RoomServiceTest {

    private final RoomRepository roomRepository = mock(RoomRepository.class);
    private final RoomMemberRepository roomMemberRepository = mock(RoomMemberRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final AuthTokenService authTokenService = new AuthTokenService("test-secret");
    private final RoomService service = new RoomService(
            roomRepository, roomMemberRepository, userRepository, authTokenService);

    @Test
    void createsPrivateRoomAndAddsOwnerAsMember() {
        when(userRepository.existsById(42L)).thenReturn(true);
        when(roomRepository.save(any(Room.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Room room = service.createPrivateRoom("private", "secret", 42L);

        assertEquals(42L, room.getOwnerId());
        assertNotEquals("secret", room.getPassword());
        assertTrue(authTokenService.verifyPassword("secret", room.getPassword()));
        verify(roomMemberRepository).save(any(RoomMember.class));
    }

    @Test
    void rejectsRoomCreationForUnknownOwnerWithoutSaving() {
        when(userRepository.existsById(404L)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class,
                () -> service.createPrivateRoom("private", "secret", 404L));

        verify(roomRepository, never()).save(any(Room.class));
        verify(roomMemberRepository, never()).save(any(RoomMember.class));
    }

    @Test
    void returnsOnlyRoomsTheUserBelongsTo() {
        when(userRepository.existsById(42L)).thenReturn(true);
        when(roomMemberRepository.findAllById_UserId(42L))
                .thenReturn(List.of(new RoomMember(42L, 9L)));
        Room memberRoom = new Room("member-room", 42L, "hashed");
        when(roomRepository.findAllById(List.of(9L))).thenReturn(List.of(memberRoom));

        assertEquals(List.of(memberRoom), service.findRoomsForMember(42L));
    }
}
