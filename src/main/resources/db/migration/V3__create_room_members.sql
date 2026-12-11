CREATE TABLE RoomMembers (
    user_id BIGINT NOT NULL,
    room_id BIGINT NOT NULL,

    joined_at DATETIME2(2) NOT NULL
        CONSTRAINT df_roomMembers_joined_at
        DEFAULT SYSUTCDATETIME(),

    CONSTRAINT fk_roomMembers_users
        FOREIGN KEY (user_id)
        REFERENCES Users(user_id)
        ON DELETE CASCADE,

    CONSTRAINT fk_roomMembers_rooms
        FOREIGN KEY (room_id)
        REFERENCES Rooms(room_id)
        ON DELETE CASCADE,

    CONSTRAINT pk_roomMembers
        PRIMARY KEY (user_id, room_id)
);