package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.RentDue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface RentDueRepository extends JpaRepository <RentDue, Long>{

    boolean existsByTenantIdAndRentMonth(Long tenantId, LocalDate rentMonth);

    List<RentDue> findAllByOrderByDueDateAscIdAsc();

    List<RentDue> findByTenantId(Long tenantId);

    List<RentDue> findByTenantIdOrderByRentMonthDesc(Long tenantId);

    @Query("select sum(d.amountDue) from RentDue d where d.rentMonth = :rentMonth")
    BigDecimal sumAmountDueForMonth(@Param("rentMonth") LocalDate rentMonth);
}