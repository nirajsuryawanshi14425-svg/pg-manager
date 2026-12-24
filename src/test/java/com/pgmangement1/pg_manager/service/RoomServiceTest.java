package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Room correction and deletion rules (mocked repositories, no database). */
class RoomServiceTest {

    private RoomRepository rooms;
    private TenantRepository tenants;
    private PgService pgService;
    private AuditLogService audit;
    private RoomService service;
    private Room room;

    @BeforeEach
    void setUp() {
        rooms = mock(RoomRepository.class);
        tenants = mock(TenantRepository.class);
        pgService = mock(PgService.class);
        audit = mock(AuditLogService.class);
        service = new RoomService(rooms, tenants, pgService, audit);

        Pg pg = new Pg();
        pg.setId(1L);
        pg.setName("Alpha");
        room = new Room();
        room.setId(10L);
        room.setPg(pg);
        room.setRoomNumber("1O1");           // typed with the letter O by mistake
        room.setCapacity(3);
        room.setRentPerBed(new BigDecimal("5000"));
        room.setActive(true);
        when(rooms.findById(10L)).thenReturn(Optional.of(room));
    }

    @Test
    void unusedRoomCanBeDeletedAndIsLoggedWithItsOldValues() {
        when(tenants.existsByRoomId(10L)).thenReturn(false);

        service.deleteRoom(10L);

        verify(rooms).delete(room);
        verify(audit).record(eq(AuditAction.ROOM_DELETED), eq(room.getPg()), eq(10L), contains("1O1"), any(), isNull());
    }

    @Test
    void roomWithCurrentOrPastTenantsCannotBeDeleted() {
        when(tenants.existsByRoomId(10L)).thenReturn(true);

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> service.deleteRoom(10L));

        assertTrue(e.getMessage().contains("Edit the room instead"));
        verify(rooms, never()).delete(any());
        verify(audit, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void roomOfAnotherPgCannotBeDeleted() {
        doThrow(new IllegalArgumentException("This record belongs to a different PG. Switch to that PG to open it."))
                .when(pgService).check(any());

        assertThrows(IllegalArgumentException.class, () -> service.deleteRoom(10L));

        verify(rooms, never()).delete(any());
    }

    @Test
    void wrongRoomNumberCanBeCorrectedKeepingTheSameRoomRecord() {
        when(rooms.existsByPgIdAndRoomNumberAndIdNot(1L, "101", 10L)).thenReturn(false);

        service.updateRoom(10L, " 101 ", 3, new BigDecimal("5000"), true);

        assertEquals("101", room.getRoomNumber());
        assertEquals(10L, room.getId());
        verify(rooms).save(room);
        // tenants are linked to the room record, which is the same record, so nothing about them is touched
        verify(tenants, never()).save(any());
        verify(audit).record(eq(AuditAction.ROOM_UPDATED), any(), eq(10L), anyString(), any(), any());
    }

    @Test
    void duplicateNumberInTheSamePgIsRejected() {
        when(rooms.existsByPgIdAndRoomNumberAndIdNot(1L, "102", 10L)).thenReturn(true);

        assertThrows(IllegalArgumentException.class,
                () -> service.updateRoom(10L, "102", 3, new BigDecimal("5000"), true));

        assertEquals("1O1", room.getRoomNumber());
        verify(rooms, never()).save(any());
    }

    @Test
    void sameNumberIsAllowedInAnotherPg() {
        Pg other = new Pg();
        other.setId(2L);
        Room inOther = new Room();
        inOther.setId(20L);
        inOther.setPg(other);
        inOther.setRoomNumber("1O1");
        inOther.setCapacity(2);
        inOther.setRentPerBed(new BigDecimal("4000"));
        inOther.setActive(true);
        when(rooms.findById(20L)).thenReturn(Optional.of(inOther));
        // "101" exists in PG 1, but the lookup is per PG, so PG 2 does not see it
        when(rooms.existsByPgIdAndRoomNumberAndIdNot(1L, "101", 20L)).thenReturn(true);
        when(rooms.existsByPgIdAndRoomNumberAndIdNot(2L, "101", 20L)).thenReturn(false);

        service.updateRoom(20L, "101", 2, new BigDecimal("4000"), true);

        assertEquals("101", inOther.getRoomNumber());
        verify(rooms).save(inOther);
    }
}
