package com.chatserver.repositories;

import com.chatserver.models.RoomMember;
import com.chatserver.models.RoomMemberId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RoomMemberRepository extends JpaRepository<RoomMember, RoomMemberId> {
    List<RoomMember> findAllById_UserId(Long userId);
}
