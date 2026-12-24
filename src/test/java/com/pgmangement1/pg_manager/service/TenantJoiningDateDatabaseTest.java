package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.PgRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/** End to end on the test database: a joining-date correction keeps rent and payments, later rent uses the new day. */
@SpringBootTest
@Transactional
class TenantJoiningDateDatabaseTest {

    @Autowired PgRepository pgs;
    @Autowired RoomRepository rooms;
    @Autowired TenantRepository tenants;
    @Autowired RentDueRepository dues;
    @Autowired PaymentRepository payments;
    @Autowired DueDateService dueDateService;
    @Autowired RentService rentService;

    @Test
    void existingRentAndPaymentsSurviveAndLaterRentUsesTheCorrectedDay() {
        Pg pg = new Pg();
        pg.setName("Join-" + UUID.randomUUID());
        pg = pgs.save(pg);
        Room room = new Room();
        room.setPg(pg);
        room.setRoomNumber("1");
        room.setCapacity(2);
        room.setRentPerBed(new BigDecimal("5000"));
        room = rooms.save(room);

        LocalDate wrong = LocalDate.now().minusMonths(3).withDayOfMonth(25);
        LocalDate right = wrong.withDayOfMonth(26);
        Tenant t = new Tenant();
        t.setName("Rahul Sharma");
        t.setPhone("9876543210");
        t.setRoom(room);
        t.setMonthlyRent(new BigDecimal("5000"));
        t.setFirstMonthPolicy(DueDateService.FULL);
        t.setJoinDate(wrong);
        t = tenants.save(t);

        rentService.generateDues();
        List<RentDue> before = dues.findByTenantId(t.getId());
        assertFalse(before.isEmpty());
        Payment p = new Payment();
        p.setRentDue(before.get(0));
        p.setAmount(new BigDecimal("1000"));
        p.setPaidDate(LocalDate.now());
        p.setPaymentMode("CASH");
        p = payments.save(p);

        Map<Long, String> snapshot = new HashMap<>();
        for (RentDue d : before) {
            snapshot.put(d.getId(), d.getRentMonth() + "|" + d.getDueDate() + "|" + d.getAmountDue().toPlainString());
        }

        PgService pgService = mock(PgService.class);
        TenantService service = new TenantService(tenants, rooms, dues, payments, pgService, dueDateService,
                mock(AuditLogService.class), mock(TransactionTemplate.class));
        List<String> warnings = service.correctJoiningDate(t.getId(), right);

        assertEquals(right, tenants.findById(t.getId()).orElseThrow().getJoinDate());
        assertFalse(warnings.isEmpty(), "existing rent still shows the old day, so the owner is warned");
        for (RentDue d : dues.findByTenantId(t.getId())) {
            assertEquals(snapshot.get(d.getId()),
                    d.getRentMonth() + "|" + d.getDueDate() + "|" + d.getAmountDue().toPlainString(),
                    "existing rent must not change");
        }
        assertEquals(0, new BigDecimal("1000").compareTo(payments.sumByRentDueId(before.get(0).getId())));

        // generation afterwards: nothing existing changes, nothing is duplicated, new months use day 26
        rentService.generateDues();
        List<RentDue> after = dues.findByTenantId(t.getId());
        assertEquals(after.size(), after.stream().map(RentDue::getRentMonth).distinct().count());
        for (RentDue d : after) {
            String old = snapshot.get(d.getId());
            if (old != null) {
                assertEquals(old, d.getRentMonth() + "|" + d.getDueDate() + "|" + d.getAmountDue().toPlainString());
            } else {
                assertEquals(26, d.getDueDate().getDayOfMonth());
            }
        }
    }
}
