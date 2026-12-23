package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.config.Fmt;
import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/** Payment rules of RentService.addPayment, with mocked repositories (no database). */
class PaymentRulesTest {

    private RentDueRepository dues;
    private PaymentRepository payments;
    private PgService pgService;
    private AuditLogService audit;
    private RentService service;
    private RentDue due;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        dues = mock(RentDueRepository.class);
        payments = mock(PaymentRepository.class);
        pgService = mock(PgService.class);
        audit = mock(AuditLogService.class);
        TransactionTemplate tx = mock(TransactionTemplate.class);
        doAnswer(i -> {
            ((Consumer<Object>) i.getArgument(0)).accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());

        service = new RentService(dues, payments, mock(TenantRepository.class), pgService,
                mock(DueDateService.class), audit, tx, new Fmt());

        Pg pg = new Pg();
        pg.setId(1L);
        pg.setName("Alpha");
        Room room = new Room();
        room.setPg(pg);
        room.setRoomNumber("101");
        Tenant tenant = new Tenant();
        tenant.setId(3L);
        tenant.setName("Ravi Kumar");
        tenant.setRoom(room);
        due = new RentDue();
        due.setId(5L);
        due.setTenant(tenant);
        due.setRentMonth(LocalDate.now().withDayOfMonth(1));
        due.setDueDate(LocalDate.now());
        due.setAmountDue(new BigDecimal("5000.00"));

        when(dues.findById(5L)).thenReturn(Optional.of(due));
        when(payments.sumByRentDueId(5L)).thenReturn(new BigDecimal("1000.00"));
        when(payments.save(any(Payment.class))).thenAnswer(i -> {
            Payment p = i.getArgument(0);
            p.setId(99L);
            return p;
        });
    }

    @Test
    void validPaymentIsSavedWithTwoDecimalsAndLogged() {
        service.addPayment(5L, new BigDecimal("2000"), LocalDate.now(), "UPI", "  ref1 ", false);

        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertEquals(new BigDecimal("2000.00"), saved.getValue().getAmount());
        assertEquals("UPI", saved.getValue().getPaymentMode());
        assertEquals("ref1", saved.getValue().getReferenceNo());
        verify(audit).record(any(), any(), eq(99L), anyString(), any(), any());
    }

    @Test
    void paymentCannotExceedWhatIsPending() {
        assertThrows(IllegalStateException.class,
                () -> service.addPayment(5L, new BigDecimal("4000.01"), LocalDate.now(), "CASH", null, false));
        verify(payments, never()).save(any());
        // exactly the pending amount is fine
        service.addPayment(5L, new BigDecimal("4000.00"), LocalDate.now(), "CASH", null, false);
        verify(payments).save(any());
    }

    @Test
    void fullyPaidRentAcceptsNoMorePayments() {
        when(payments.sumByRentDueId(5L)).thenReturn(new BigDecimal("5000.00"));
        assertThrows(IllegalStateException.class,
                () -> service.addPayment(5L, new BigDecimal("1"), LocalDate.now(), "CASH", null, false));
        verify(payments, never()).save(any());
    }

    @Test
    void invalidAmountsModesAndDatesAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.addPayment(5L, BigDecimal.ZERO, LocalDate.now(), "CASH", null, false));
        assertThrows(IllegalArgumentException.class,
                () -> service.addPayment(5L, new BigDecimal("-5"), LocalDate.now(), "CASH", null, false));
        assertThrows(IllegalArgumentException.class,
                () -> service.addPayment(5L, new BigDecimal("100"), LocalDate.now(), "CHEQUE", null, false));
        assertThrows(IllegalArgumentException.class,
                () -> service.addPayment(5L, new BigDecimal("100"), LocalDate.now().plusDays(1), "CASH", null, false));
        verify(payments, never()).save(any());
    }

    @Test
    void identicalPaymentIsBlockedUnlessMarkedSeparate() {
        LocalDate today = LocalDate.now();
        when(payments.existsByRentDueIdAndAmountAndPaymentModeAndPaidDate(
                eq(5L), eq(new BigDecimal("500.00")), eq("CASH"), eq(today))).thenReturn(true);

        assertThrows(IllegalStateException.class,
                () -> service.addPayment(5L, new BigDecimal("500"), today, "CASH", null, false));
        verify(payments, never()).save(any());

        service.addPayment(5L, new BigDecimal("500"), today, "CASH", null, true);
        verify(payments).save(any());
    }

    @Test
    void rentOfAnotherPgCannotBePaidFromThisOne() {
        doThrow(new IllegalArgumentException("This record belongs to a different PG. Switch to that PG to open it."))
                .when(pgService).check(any());
        assertThrows(IllegalArgumentException.class,
                () -> service.addPayment(5L, new BigDecimal("100"), LocalDate.now(), "CASH", null, false));
        verify(payments, never()).save(any());
    }

    @Test
    void unknownRentRecordIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.addPayment(404L, new BigDecimal("100"), LocalDate.now(), "CASH", null, false));
        verify(payments, never()).save(any());
        verify(dues, atLeastOnce()).findById(anyLong());
    }
}
