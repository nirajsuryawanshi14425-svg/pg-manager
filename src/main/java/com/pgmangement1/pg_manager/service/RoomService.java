package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.audit.AuditSnapshots;
import com.pgmangement1.pg_manager.audit.AuditValues;
import com.pgmangement1.pg_manager.dto.RoomView;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
public class RoomService {

    private final RoomRepository roomRepository;
    private final TenantRepository tenantRepository;
    private final PgService pgService;
    private final AuditLogService audit;

    public RoomService(RoomRepository roomRepository,
                       TenantRepository tenantRepository,
                       PgService pgService,
                       AuditLogService audit) {
        this.roomRepository = roomRepository;
        this.tenantRepository = tenantRepository;
        this.pgService = pgService;
        this.audit = audit;
    }

    public List<Room> getAllRooms() {
        return roomRepository.findByPgIdOrderByRoomNumberAsc(pgService.currentId());
    }

    public Room getRoom(Long id) {
        Room room = roomRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Room not found"));
        pgService.check(room.getPg());
        return room;
    }

    @Transactional
    public Room saveRoom(Room room) {
        room.setId(null);
        room.setPg(pgService.current());
        if (room.getRoomNumber() != null) {
            room.setRoomNumber(room.getRoomNumber().trim());
        }
        Room saved = roomRepository.save(room);

        audit.record(AuditAction.ROOM_ADDED, saved.getPg(), saved.getId(),
                "Room " + saved.getRoomNumber() + " was added with " + saved.getCapacity() + " bed(s)",
                null, AuditSnapshots.room(saved));
        return saved;
    }

    @Transactional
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
        if (roomRepository.existsByPgIdAndRoomNumberAndIdNot(room.getPg().getId(), number, id)) {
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

        Map<String, String> before = AuditSnapshots.room(room);
        boolean wasActive = room.isActive();

        room.setRoomNumber(number);
        room.setCapacity(capacity);
        room.setRentPerBed(rentPerBed);
        room.setActive(active);
        roomRepository.save(room);

        AuditValues.Diff diff = AuditValues.diff(before, AuditSnapshots.room(room));
        if (!diff.isEmpty()) {
            AuditAction action = AuditAction.ROOM_UPDATED;
            if (wasActive && !active) {
                action = AuditAction.ROOM_DEACTIVATED;
            } else if (!wasActive && active) {
                action = AuditAction.ROOM_ACTIVATED;
            }
            audit.record(action, room.getPg(), room.getId(),
                    "Room " + room.getRoomNumber() + ": " + action.getLabel().toLowerCase(),
                    diff.before(), diff.after());
        }
    }

    /** Rooms of the current PG that have, or ever had, a tenant: these can be edited but never deleted. */
    public List<Long> roomIdsInUse() {
        return tenantRepository.roomIdsWithTenantHistory(pgService.currentId());
    }

    /**
     * Deletes a room that was never used (for example one created with a wrong number by mistake).
     * A room that has, or ever had, a tenant is refused, because the tenant's rent, payments and receipts
     * belong to that tenant's room history; the room should be edited instead.
     */
    @Transactional
    public void deleteRoom(Long id) {
        Room room = getRoom(id);

        if (tenantRepository.existsByRoomId(id)) {
            throw new IllegalStateException("Room " + room.getRoomNumber() + " cannot be deleted because it has, or "
                    + "once had, tenants and their rent history. Edit the room instead: you can correct its number "
                    + "or mark it unavailable.");
        }

        Map<String, String> before = AuditSnapshots.room(room);
        audit.record(AuditAction.ROOM_DELETED, room.getPg(), room.getId(),
                "Room " + room.getRoomNumber() + " was deleted (it had no tenants)",
                before, null);
        roomRepository.delete(room);
    }

    public List<RoomView> getRoomViews() {
        return getAllRooms().stream().map(room -> {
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