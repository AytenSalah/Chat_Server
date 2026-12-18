package com.chatserver.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "room_counters")
public class RoomCounter {

    @Id
    @Column(name = "room_id")
    private Long roomId;

    @Column(name = "last_sequence_number", nullable = false)
    private long lastSequenceNumber;

    protected RoomCounter() {
    }

    public RoomCounter(Long roomId, long lastSequenceNumber) {
        this.roomId = roomId;
        this.lastSequenceNumber = lastSequenceNumber;
    }

    public Long getRoomId() {
        return roomId;
    }

    public long getLastSequenceNumber() {
        return lastSequenceNumber;
    }

    public void setLastSequenceNumber(long lastSequenceNumber) {
        this.lastSequenceNumber = lastSequenceNumber;
    }
}
