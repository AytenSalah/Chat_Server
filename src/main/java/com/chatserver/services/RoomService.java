package com.chatserver.services;

import com.chatserver.exception.ResourceNotFoundException;
import com.chatserver.models.Room;
import com.chatserver.models.RoomMember;
import com.chatserver.repositories.RoomMemberRepository;
import com.chatserver.repositories.RoomRepository;
import com.chatserver.repositories.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class RoomService {

    private final RoomRepository roomRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final UserRepository userRepository;
    private final AuthTokenService authTokenService;

    public RoomService(RoomRepository roomRepository,
                       RoomMemberRepository roomMemberRepository,
                       UserRepository userRepository,
                       AuthTokenService authTokenService) {
        this.roomRepository = roomRepository;
        this.roomMemberRepository = roomMemberRepository;
        this.userRepository = userRepository;
        this.authTokenService = authTokenService;
    }

    @Transactional
    public Room createPrivateRoom(String roomName, String password, long ownerId) {
        if (!userRepository.existsById(ownerId)) {
            throw new ResourceNotFoundException("User not found");
        }

        Room room = roomRepository.save(new Room(
                roomName,
                ownerId,
                authTokenService.hashPassword(password)
        ));
        roomMemberRepository.save(new RoomMember(ownerId, room.getRoomId()));
        return room;
    }

    @Transactional(readOnly = true)
    public List<Room> findRoomsForMember(long userId) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User not found");
        }

        List<Long> roomIds = roomMemberRepository.findAllById_UserId(userId).stream()
                .map(membership -> membership.getId().getRoomId())
                .toList();
        return roomIds.isEmpty() ? List.of() : roomRepository.findAllById(roomIds);
    }
}
