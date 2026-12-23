package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Query("select sum(p.amount) from Payment p where p.rentDue.id = :dueId")
    BigDecimal sumByRentDueId(@Param("dueId") Long dueId);

    /** [rentDueId, total paid] for every rent record of a PG that has payments: one query instead of one per record. */
    @Query("select p.rentDue.id, sum(p.amount) from Payment p "
            + "where p.rentDue.tenant.room.pg.id = :pgId group by p.rentDue.id")
    List<Object[]> totalsPerRentDue(@Param("pgId") Long pgId);

    @Query("select sum(p.amount) from Payment p where p.rentDue.id = :dueId and p.id <= :paymentId")
    BigDecimal sumUpToPayment(@Param("dueId") Long dueId, @Param("paymentId") Long paymentId);

    @Query("select sum(p.amount) from Payment p where p.paidDate >= :startDate and p.paidDate <= :endDate "
            + "and p.rentDue.tenant.room.pg.id = :pgId")
    BigDecimal sumPaidBetween(@Param("startDate") LocalDate startDate,
                              @Param("endDate") LocalDate endDate,
                              @Param("pgId") Long pgId);

    @Query("select sum(p.amount) from Payment p "
            + "where p.rentDue.rentMonth = :rentMonth and p.rentDue.tenant.room.pg.id = :pgId")
    BigDecimal sumForRentMonth(@Param("rentMonth") LocalDate rentMonth, @Param("pgId") Long pgId);

    /** Payments made against rent whose DUE DATE falls between two dates. */
    @Query("select sum(p.amount) from Payment p where p.rentDue.dueDate >= :startDate "
            + "and p.rentDue.dueDate <= :endDate and p.rentDue.tenant.room.pg.id = :pgId")
    BigDecimal sumForDueDateBetween(@Param("startDate") LocalDate startDate,
                                    @Param("endDate") LocalDate endDate,
                                    @Param("pgId") Long pgId);

    List<Payment> findTop10ByRentDueTenantRoomPgIdOrderByPaidDateDescIdDesc(Long pgId);

    List<Payment> findByRentDueTenantIdOrderByPaidDateDescIdDesc(Long tenantId);

    List<Payment> findByRentDueTenantRoomPgId(Long pgId);

    boolean existsByRentDueIdAndAmountAndPaymentModeAndPaidDate(Long rentDueId, BigDecimal amount,
                                                                String paymentMode, LocalDate paidDate);
}