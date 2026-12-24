package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PgRepository;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Real-database checks (test database under target/, rolled back) for the room rules. */
@SpringBootTest
@Transactional
class RoomDatabaseRulesTest {

    @Autowired PgRepository pgs;
    @Autowired RoomRepository rooms;
    @Autowired TenantRepository tenants;

    private Pg pg() {
        Pg pg = new Pg();
        pg.setName("Rooms-" + UUID.randomUUID());
        return pgs.save(pg);
    }

    private Room room(Pg pg, String number) {
        Room room = new Room();
        room.setPg(pg);
        room.setRoomNumber(number);
        room.setCapacity(2);
        room.setRentPerBed(new BigDecimal("5000"));
        return rooms.saveAndFlush(room);
    }

    @Test
    void sameNumberIsAllowedInDifferentPgsButNotTwiceInOne() {
        Pg a = pg();
        Pg b = pg();
        room(a, "101");
        assertDoesNotThrow(() -> room(b, "101"));
        assertThrows(DataIntegrityViolationException.class, () -> room(a, "101"));
    }

    @Test
    void correctingTheNumberKeepsTheIdAndTheTenantLink() {
        Pg a = pg();
        Room wrong = room(a, "1O1");
        Long id = wrong.getId();
        Tenant t = new Tenant();
        t.setName("Ravi");
        t.setRoom(wrong);
        t.setJoinDate(LocalDate.now().minusMonths(1));
        t = tenants.saveAndFlush(t);

        wrong.setRoomNumber("101");
        rooms.saveAndFlush(wrong);

        Room after = rooms.findById(id).orElseThrow();
        assertEquals("101", after.getRoomNumber());
        assertEquals(id, tenants.findById(t.getId()).orElseThrow().getRoom().getId());
    }

    @Test
    void roomsWithTenantHistoryAreReportedAsInUseEvenAfterTheTenantLeft() {
        Pg a = pg();
        Pg b = pg();
        Room used = room(a, "1");
        Room leftOnly = room(a, "2");
        Room unused = room(a, "3");
        Room otherPgUsed = room(b, "1");
        for (Room r : List.of(used, otherPgUsed)) {
            Tenant t = new Tenant();
            t.setName("T");
            t.setRoom(r);
            tenants.save(t);
        }
        Tenant gone = new Tenant();
        gone.setName("Gone");
        gone.setRoom(leftOnly);
        gone.setLeaveDate(LocalDate.now().minusDays(5));
        tenants.saveAndFlush(gone);

        List<Long> inUse = tenants.roomIdsWithTenantHistory(a.getId());

        assertTrue(inUse.contains(used.getId()));
        assertTrue(inUse.contains(leftOnly.getId()));
        assertFalse(inUse.contains(unused.getId()));
        assertFalse(inUse.contains(otherPgUsed.getId()), "another PG's rooms are never reported");
        assertTrue(tenants.existsByRoomId(leftOnly.getId()));
        assertFalse(tenants.existsByRoomId(unused.getId()));
    }
}
