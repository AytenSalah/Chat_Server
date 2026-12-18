package com.chatserver.controllers;

import com.chatserver.exception.BadRequestException;
import com.chatserver.exception.ConflictException;
import com.chatserver.exception.ResourceNotFoundException;
import com.chatserver.exception.UnauthorizedException;
import com.chatserver.models.Room;
import com.chatserver.models.User;
import com.chatserver.repositories.UserRepository;
import com.chatserver.services.AuthTokenService;
import com.chatserver.services.RoomService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
public class UserRoomController {

    private final UserRepository userRepository;
    private final RoomService roomService;
    private final AuthTokenService authTokenService;

    public UserRoomController(UserRepository userRepository,
                              RoomService roomService,
                              AuthTokenService authTokenService) {
        this.userRepository = userRepository;
        this.roomService = roomService;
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
        long userId = resolveUserId(authorization, headerUserId, principal);
        Room room = roomService.createPrivateRoom(request.roomName(), request.password(), userId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new RoomResponse(room.getRoomId(), room.getRoomName(), room.getOwnerId()));
    }

    @GetMapping({"/api/rooms", "/rooms"})
    public ResponseEntity<List<RoomResponse>> listRooms(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                        @RequestHeader(value = "X-User-Id", required = false) Long userId,
                                                        Principal principal) {
        long authenticatedUserId = resolveUserId(authorization, userId, principal);
        List<RoomResponse> rooms = roomService.findRoomsForMember(authenticatedUserId).stream()
                .map(room -> new RoomResponse(room.getRoomId(), room.getRoomName(), room.getOwnerId()))
                .toList();
        return ResponseEntity.ok(rooms);
    }

    private long resolveUserId(String authorization, Long headerUserId, Principal principal) {
        Long userId = headerUserId;
        if (authorization != null) {
            String token = authorization.startsWith("Bearer ")
                    ? authorization.substring(7).trim()
                    : authorization.trim();
            userId = authTokenService.verifyToken(token);
            if (userId == null) {
                throw new UnauthorizedException("Invalid or missing authentication");
            }
        } else if (principal != null) {
            try {
                userId = Long.valueOf(principal.getName());
            } catch (NumberFormatException ex) {
                throw new BadRequestException("Invalid authentication principal");
            }
        }
        if (userId == null) {
            throw new UnauthorizedException("Invalid or missing authentication");
        }
        return userId;
    }
}
