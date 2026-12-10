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

    @Query("select sum(p.amount) from Payment p where p.rentDue.id = :dueId and p.id <= :paymentId")
    BigDecimal sumUpToPayment(@Param("dueId") Long dueId, @Param("paymentId") Long paymentId);

    @Query("select sum(p.amount) from Payment p where p.paidDate >= :startDate and p.paidDate <= :endDate")
    BigDecimal sumPaidBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Query("select sum(p.amount) from Payment p where p.rentDue.rentMonth = :rentMonth")
    BigDecimal sumForRentMonth(@Param("rentMonth") LocalDate rentMonth);

    List<Payment> findTop10ByOrderByPaidDateDescIdDesc();

    List<Payment> findByRentDueTenantIdOrderByPaidDateDescIdDesc(Long tenantId);

    boolean existsByRentDueIdAndAmountAndPaymentModeAndPaidDate(Long rentDueId, BigDecimal amount,
                                                                String paymentMode, LocalDate paidDate);
}