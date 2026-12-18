package com.chatserver.repositories;

import com.chatserver.models.RoomMember;
import com.chatserver.models.RoomMemberId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomMemberRepository extends JpaRepository<RoomMember, RoomMemberId> {
    boolean existsById(RoomMemberId id);
}
