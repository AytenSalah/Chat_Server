CREATE INDEX ix_rooms_owner_id
    ON Rooms (owner_id);

CREATE INDEX ix_room_members_room_id
    ON RoomMembers (room_id);

CREATE INDEX ix_messages_room_sequence
    ON Message (room_id, sequence_number);
