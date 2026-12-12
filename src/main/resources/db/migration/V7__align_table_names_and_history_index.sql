EXEC sp_rename N'dbo.Users', N'users_rename_tmp';
EXEC sp_rename N'dbo.users_rename_tmp', N'users';

EXEC sp_rename N'dbo.Rooms', N'rooms_rename_tmp';
EXEC sp_rename N'dbo.rooms_rename_tmp', N'rooms';

EXEC sp_rename N'dbo.RoomMembers', N'room_members';
EXEC sp_rename N'dbo.Message', N'messages';
EXEC sp_rename N'dbo.RoomCounters', N'room_counters';

ALTER TABLE dbo.room_counters DROP CONSTRAINT fk_room_counters_rooms;
ALTER TABLE dbo.room_counters
    ADD CONSTRAINT fk_room_counters_rooms
        FOREIGN KEY (room_id) REFERENCES dbo.rooms (room_id) ON DELETE CASCADE;

ALTER TABLE dbo.room_members
    ADD CONSTRAINT uq_room_members_membership UNIQUE (room_id, user_id);

CREATE NONCLUSTERED INDEX ix_messages_room_history
    ON dbo.messages (room_id, sequence_number)
    INCLUDE (message_id, sender_id, client_message_id, content, created_at);
