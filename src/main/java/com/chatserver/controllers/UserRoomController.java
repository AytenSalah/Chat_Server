package com.chatserver.controllers;

import com.chatserver.exception.BadRequestException;
import com.chatserver.exception.ConflictException;
import com.chatserver.exception.ResourceNotFoundException;
import com.chatserver.exception.UnauthorizedException;
import com.chatserver.models.Room;
import com.chatserver.models.RoomMember;
import com.chatserver.models.RoomMemberId;
import com.chatserver.models.User;
import com.chatserver.repositories.RoomMemberRepository;
import com.chatserver.repositories.RoomRepository;
import com.chatserver.repositories.UserRepository;
import com.chatserver.services.AuthTokenService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
public class UserRoomController {

    private final UserRepository userRepository;
    private final RoomRepository roomRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final AuthTokenService authTokenService;

    public UserRoomController(UserRepository userRepository,
                              RoomRepository roomRepository,
                              RoomMemberRepository roomMemberRepository,
                              AuthTokenService authTokenService) {
        this.userRepository = userRepository;
        this.roomRepository = roomRepository;
        this.roomMemberRepository = roomMemberRepository;
        this.authTokenService = authTokenService;
    }

    public record CreateUserRequest(
            @NotBlank @Size(max = 50) String username
    ) {}

    public record UserResponse(long userId, String username) {}

    public record CreateRoomRequest(
            @NotBlank @Size(max = 50) String roomName,
            @NotBlank @Size(max = 255) String password
    ) {}

    public record RoomResponse(long roomId, String roomName, long ownerId) {}

    @GetMapping({"/health", "/api/health"})
    public ResponseEntity<java.util.Map<String, String>> health() {
        return ResponseEntity.ok(java.util.Map.of("status", "ok"));
    }

    @PostMapping({"/api/users", "/users"})
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
        if (userRepository.findByUsername(request.username()).isPresent()) {
            throw new ConflictException("Username already exists");
        }
        User user = userRepository.save(new User(request.username()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new UserResponse(user.getUserId(), user.getUsername()));
    }

    @GetMapping({"/api/users/{id}", "/users/{id}"})
    public ResponseEntity<UserResponse> getUser(@PathVariable long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return ResponseEntity.ok(new UserResponse(user.getUserId(), user.getUsername()));
    }

    @PostMapping({"/api/rooms", "/rooms"})
    public ResponseEntity<RoomResponse> createRoom(@Valid @RequestBody CreateRoomRequest request,
                                                   @RequestHeader(value = "Authorization", required = false) String authorization,
                                                   @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                                   Principal principal) {
        Long userId = headerUserId;
        if (authorization != null) {
            String token = authorization.startsWith("Bearer ") ? authorization.substring(7).trim() : authorization.trim();
            Long tokenUserId = authTokenService.verifyToken(token);
            if (tokenUserId == null) {
                throw new UnauthorizedException("Invalid or missing authentication");
            }
            userId = tokenUserId;
        } else if (principal != null) {
            try {
                userId = Long.valueOf(principal.getName());
            } catch (NumberFormatException ignored) {
                throw new BadRequestException("Invalid authentication principal");
            }
        }
        if (userId == null) {
            throw new UnauthorizedException("Invalid or missing authentication");
        }
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User not found");
        }

        Room room = roomRepository.save(new Room(
                request.roomName(),
                userId,
                authTokenService.hashPassword(request.password())
        ));
        roomMemberRepository.save(new RoomMember(userId, room.getRoomId()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new RoomResponse(room.getRoomId(), room.getRoomName(), room.getOwnerId()));
    }

    @GetMapping({"/api/rooms", "/rooms"})
    public ResponseEntity<List<RoomResponse>> listRooms(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                        @RequestHeader(value = "X-User-Id", required = false) Long userId,
                                                        Principal principal) {
        Long authenticatedUserId = userId;
        if (authorization != null) {
            String token = authorization.startsWith("Bearer ") ? authorization.substring(7).trim() : authorization.trim();
            authenticatedUserId = authTokenService.verifyToken(token);
        } else if (principal != null) {
            try {
                authenticatedUserId = Long.valueOf(principal.getName());
            } catch (NumberFormatException ignored) {
            }
        }
        if (authenticatedUserId == null) {
            throw new UnauthorizedException("Invalid or missing authentication");
        }
        long finalAuthenticatedUserId = authenticatedUserId;
        List<RoomResponse> rooms = roomRepository.findAll().stream()
                .filter(room -> roomMemberRepository.existsById(new RoomMemberId(finalAuthenticatedUserId, room.getRoomId())))
                .map(room -> new RoomResponse(room.getRoomId(), room.getRoomName(), room.getOwnerId()))
                .toList();
        return ResponseEntity.ok(rooms);
    }
}
