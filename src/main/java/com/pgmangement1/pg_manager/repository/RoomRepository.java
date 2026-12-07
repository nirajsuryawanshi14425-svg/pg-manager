package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomRepository extends JpaRepository<Room, Long> {

    boolean existsByRoomNumberAndIdNot(String roomNumber, Long id);
}
