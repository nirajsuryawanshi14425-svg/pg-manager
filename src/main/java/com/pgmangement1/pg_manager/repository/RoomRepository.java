package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RoomRepository extends JpaRepository<Room, Long> {

    List<Room> findByPgIdOrderByRoomNumberAsc(Long pgId);

    boolean existsByPgIdAndRoomNumberAndIdNot(Long pgId, String roomNumber, Long id);

    long countByPgId(Long pgId);
}