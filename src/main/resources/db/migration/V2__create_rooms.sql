CREATE TABLE Rooms (
    room_id BIGINT IDENTITY(1,1) NOT NULL,
    room_name NVARCHAR(50) NOT NULL,
    owner_id BIGINT NOT NULL,
    password VARCHAR(255) NOT NULL,

    created_at DATETIME2(2) NOT NULL
        CONSTRAINT df_rooms_created_at DEFAULT SYSUTCDATETIME(),

    CONSTRAINT pk_rooms PRIMARY KEY (room_id),

    CONSTRAINT fk_rooms_owner FOREIGN KEY (owner_id)
        REFERENCES Users(user_id)
);