package com.chatserver.repositories;

import com.chatserver.models.Message;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<Message, Long> {

    Optional<Message> findByRoomIdAndSenderIdAndClientMessageId(Long roomId, Long senderId, UUID clientMessageId);

    List<Message> findByRoomIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
            Long roomId,
            long sequenceNumber
    );

    List<Message> findByRoomIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
            Long roomId,
            long sequenceNumber,
            Pageable pageable
    );
}
