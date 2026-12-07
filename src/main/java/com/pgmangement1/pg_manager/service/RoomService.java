package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.dto.RoomView;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

@Service
public class RoomService {

    private final RoomRepository roomRepository;
    private final TenantRepository tenantRepository;

    public RoomService(RoomRepository roomRepository, TenantRepository tenantRepository) {
        this.roomRepository = roomRepository;
        this.tenantRepository = tenantRepository;
    }

    public List<Room> getAllRooms() {
        return roomRepository.findAll();
    }

    public Room getRoom(Long id) {
        return roomRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Room not found"));
    }

    public Room saveRoom(Room room) {
        return roomRepository.save(room);
    }

    public void updateRoom(Long id, String roomNumber, int capacity, BigDecimal rentPerBed, boolean active) {
        Room room = getRoom(id);

        String number = roomNumber == null ? "" : roomNumber.trim();
        if (number.isEmpty()) {
            throw new IllegalArgumentException("Enter a room number");
        }
        if (capacity < 1) {
            throw new IllegalArgumentException("Beds must be at least 1");
        }
        if (rentPerBed == null || rentPerBed.signum() < 0) {
            throw new IllegalArgumentException("Enter a valid rent");
        }
        if (roomRepository.existsByRoomNumberAndIdNot(number, id)) {
            throw new IllegalArgumentException("Room " + number + " already exists");
        }

        long occupied = tenantRepository.countByRoomIdAndLeaveDateIsNull(id);
        if (capacity < occupied) {
            throw new IllegalStateException(
                    "This room has " + occupied + " tenant(s), so beds cannot be less than " + occupied);
        }
        if (!active && occupied > 0) {
            throw new IllegalStateException("Move the tenants out first before marking this room unavailable");
        }

        room.setRoomNumber(number);
        room.setCapacity(capacity);
        room.setRentPerBed(rentPerBed);
        room.setActive(active);
        roomRepository.save(room);
    }

    public List<RoomView> getRoomViews() {
        return roomRepository.findAll().stream().map(room -> {
            List<String> names = tenantRepository.findByRoomIdAndLeaveDateIsNull(room.getId())
                    .stream().map(Tenant::getName).toList();

            long occupied = names.size();
            int vacant = (int) Math.max(room.getCapacity() - occupied, 0);

            String status;
            if (!room.isActive()) {
                status = "UNAVAILABLE";
            } else if (vacant == 0) {
                status = "FULL";
            } else if (occupied == 0) {
                status = "EMPTY";
            } else {
                status = "PARTIAL";
            }

            return new RoomView(room, occupied, vacant, status, names);
        }).toList();
    }
}