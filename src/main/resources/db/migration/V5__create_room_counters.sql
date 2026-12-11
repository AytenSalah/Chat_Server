CREATE TABLE RoomCounters (
    room_id BIGINT NOT NULL,
    last_sequence_number BIGINT NOT NULL
        CONSTRAINT df_room_counters_last_sequence DEFAULT (0),

    CONSTRAINT pk_room_counters PRIMARY KEY (room_id),

    CONSTRAINT fk_room_counters_rooms FOREIGN KEY (room_id)
        REFERENCES Rooms (room_id),

    CONSTRAINT ck_room_counters_sequence
        CHECK (last_sequence_number >= 0)
);
