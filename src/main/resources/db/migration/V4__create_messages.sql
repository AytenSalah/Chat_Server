CREATE TABLE Message(
    message_id BIGINT IDENTITY(1,1) NOT NULL,
    room_id BIGINT NOT NULL,
    sender_id BIGINT NOT NULL,
    client_message_id UNIQUEIDENTIFIER NOT NULL,
    sequence_number BIGINT NOT NULL,
    content NVARCHAR(MAX) NOT NULL,
    created_at DATETIME2(3) NOT NULL
        CONSTRAINT df_messages_created_at DEFAULT SYSUTCDATETIME(),

    CONSTRAINT pk_messages PRIMARY KEY (message_id),

    CONSTRAINT fk_messages_rooms FOREIGN KEY (room_id)
        REFERENCES Rooms (room_id) ON DELETE CASCADE,

    CONSTRAINT fk_messages_users FOREIGN KEY (sender_id)
        REFERENCES Users (user_id) ON DELETE CASCADE,

    CONSTRAINT uq_messages_client UNIQUE (room_id, sender_id, client_message_id),
    CONSTRAINT uq_messages_room_sequence UNIQUE (room_id, sequence_number),
    CONSTRAINT ck_messages_sequence_positive CHECK (sequence_number > 0)
);