package com.chatserver.repositories;

import com.chatserver.models.RoomCounter;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomCounterRepository extends JpaRepository<RoomCounter, Long> {
}
