package com.chatserver.services;

import com.chatserver.exception.BadRequestException;
import com.chatserver.exception.ResourceNotFoundException;
import com.chatserver.models.Message;
import com.chatserver.models.Room;
import com.chatserver.models.RoomCounter;
import com.chatserver.models.RoomMember;
import com.chatserver.models.RoomMemberId;
import com.chatserver.models.protocol.ChatMessagePayload;
import com.chatserver.models.protocol.HistoryResponsePayload;
import com.chatserver.models.protocol.JoinSuccessPayload;
import com.chatserver.models.protocol.MessageAckPayload;
import com.chatserver.repositories.MessageRepository;
import com.chatserver.repositories.RoomCounterRepository;
import com.chatserver.repositories.RoomMemberRepository;
import com.chatserver.repositories.RoomRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
public class ChatService {

    private final RoomRepository roomRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final RoomCounterRepository roomCounterRepository;
    private final MessageRepository messageRepository;
    private final AuthTokenService authTokenService;

    @Autowired
    public ChatService(RoomRepository roomRepository,
                       RoomMemberRepository roomMemberRepository,
                       RoomCounterRepository roomCounterRepository,
                       MessageRepository messageRepository,
                       AuthTokenService authTokenService) {
        this.roomRepository = roomRepository;
        this.roomMemberRepository = roomMemberRepository;
        this.roomCounterRepository = roomCounterRepository;
        this.messageRepository = messageRepository;
        this.authTokenService = authTokenService;
    }

    public ChatService(RoomRepository roomRepository,
                       RoomMemberRepository roomMemberRepository,
                       RoomCounterRepository roomCounterRepository,
                       MessageRepository messageRepository) {
        this(roomRepository, roomMemberRepository, roomCounterRepository,
                messageRepository, new AuthTokenService());
    }

    @Transactional
    public JoinSuccessPayload joinRoom(long roomId, long userId, String password) {
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new ResourceNotFoundException("Room not found"));

        if (!authTokenService.verifyPassword(password, room.getPassword())) {
            throw new BadRequestException("Invalid room password");
        }

        RoomMemberId membershipId = new RoomMemberId(userId, roomId);
        if (!roomMemberRepository.existsById(membershipId)) {
            roomMemberRepository.save(new RoomMember(userId, roomId));
        }

        long latestSequence = roomCounterRepository.findById(roomId)
                .map(RoomCounter::getLastSequenceNumber)
                .orElse(0L);
        return new JoinSuccessPayload(roomId, userId, latestSequence);
    }

    @Transactional
    public JoinSuccessPayload joinRoom(long roomId, long userId) {
        return joinRoom(roomId, userId, "");
    }

    @Transactional
    public synchronized MessageAckPayload sendMessage(long roomId,
                                                       long senderId,
                                                       UUID clientMessageId,
                                                       String content) {
        if (clientMessageId == null) {
            throw new BadRequestException("clientMessageId is required");
        }
        if (content == null || content.isBlank()) {
            throw new BadRequestException("Message content is required");
        }

        if (!roomRepository.existsById(roomId)) {
            throw new ResourceNotFoundException("Room not found");
        }
        if (!roomMemberRepository.existsById(new RoomMemberId(senderId, roomId))) {
            throw new BadRequestException("User is not a member of the room");
        }

        var duplicate = messageRepository.findByRoomIdAndSenderIdAndClientMessageId(roomId, senderId, clientMessageId);
        if (duplicate.isPresent()) {
            return toAck(duplicate.get(), true);
        }

        RoomCounter counter = roomCounterRepository.findById(roomId)
                .orElseGet(() -> new RoomCounter(roomId, 0L));
        long sequence = counter.getLastSequenceNumber() + 1;
        counter.setLastSequenceNumber(sequence);
        roomCounterRepository.save(counter);

        Message message = messageRepository.save(
                new Message(roomId, senderId, clientMessageId, sequence, content)
        );
        return toAck(message, false);
    }

    public MessageAckPayload sendMessage(long roomId, long senderId, UUID clientMessageId,
                                         String content, int ignored) {
        return sendMessage(roomId, senderId, clientMessageId, content);
    }

    public HistoryResponsePayload fetchHistory(long roomId, long afterSequence, int limit) {
        ensureRoomExists(roomId);
        int boundedLimit = Math.max(1, Math.min(limit, 100));
        List<Message> messages = messageRepository
                .findByRoomIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
                        roomId, afterSequence, PageRequest.of(0, boundedLimit + 1));
        boolean hasMore = messages.size() > boundedLimit;
        if (hasMore) {
            messages = messages.subList(0, boundedLimit);
        }
        return new HistoryResponsePayload(
                roomId,
                afterSequence,
                boundedLimit,
                hasMore,
                messages.stream().map(this::toPayload).toList()
        );
    }

    public HistoryResponsePayload fetchHistory(long roomId, long userId, long afterSequence, int limit) {
        ensureMember(roomId, userId);
        return fetchHistory(roomId, afterSequence, limit);
    }

    public HistoryResponsePayload resume(long roomId, long userId, long lastSeenSequence, int limit) {
        ensureMember(roomId, userId);
        return fetchHistory(roomId, lastSeenSequence, limit);
    }

    public HistoryResponsePayload resume(long roomId, long lastSeenSequence, int limit) {
        return fetchHistory(roomId, lastSeenSequence, limit);
    }

    public void validateMembership(long roomId, long userId) {
        ensureMember(roomId, userId);
    }

    private void ensureRoomExists(long roomId) {
        if (!roomRepository.existsById(roomId)) {
            throw new ResourceNotFoundException("Room not found");
        }
    }

    private void ensureMember(long roomId, long userId) {
        if (!roomMemberRepository.existsById(new RoomMemberId(userId, roomId))) {
            throw new BadRequestException("User is not a member of the room");
        }
    }

    private MessageAckPayload toAck(Message message, boolean duplicate) {
        return new MessageAckPayload(
                message.getMessageId(),
                message.getRoomId(),
                message.getSenderId(),
                message.getClientMessageId(),
                message.getSequenceNumber(),
                message.getContent(),
                message.getCreatedAt().toInstant(ZoneOffset.UTC),
                duplicate
        );
    }

    private ChatMessagePayload toPayload(Message message) {
        Instant createdAt = message.getCreatedAt() == null
                ? Instant.now()
                : message.getCreatedAt().toInstant(ZoneOffset.UTC);
        return new ChatMessagePayload(
                message.getMessageId(),
                message.getRoomId(),
                message.getSenderId(),
                message.getClientMessageId(),
                message.getSequenceNumber(),
                message.getContent(),
                createdAt
        );
    }
}
