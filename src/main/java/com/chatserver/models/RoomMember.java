package com.chatserver.models;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(
        name = "room_members",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_room_members_membership",
                columnNames = {"room_id", "user_id"}
        )
)
public class RoomMember {

    @EmbeddedId
    private RoomMemberId id;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private LocalDateTime joinedAt;

    protected RoomMember() {
    }

    public RoomMember(Long userId, Long roomId) {
        this.id = new RoomMemberId(userId, roomId);
    }

    @PrePersist
    void onCreate() {
        if (joinedAt == null) {
            joinedAt = LocalDateTime.now(ZoneOffset.UTC);
        }
    }

    public RoomMemberId getId() {
        return id;
    }

    public LocalDateTime getJoinedAt() {
        return joinedAt;
    }
}
