package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.RentDue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface RentDueRepository extends JpaRepository<RentDue, Long> {

    boolean existsByTenantIdAndRentMonth(Long tenantId, LocalDate rentMonth);

    List<RentDue> findByTenantRoomPgIdOrderByDueDateAscIdAsc(Long pgId);

    List<RentDue> findByTenantId(Long tenantId);

    /** The months (first days) a tenant already has rent for: one query per tenant when generating rent. */
    @Query("select d.rentMonth from RentDue d where d.tenant.id = :tenantId")
    List<LocalDate> rentMonthsOfTenant(@Param("tenantId") Long tenantId);

    /** Ids of the tenants of a PG that already have rent for the given month. */
    @Query("select d.tenant.id from RentDue d where d.rentMonth = :rentMonth and d.tenant.room.pg.id = :pgId")
    List<Long> tenantIdsWithRentForMonth(@Param("rentMonth") LocalDate rentMonth, @Param("pgId") Long pgId);

    List<RentDue> findByTenantIdOrderByRentMonthDesc(Long tenantId);

    /** Rent whose DUE DATE falls between two dates. */
    @Query("select sum(d.amountDue) from RentDue d "
            + "where d.dueDate >= :startDate and d.dueDate <= :endDate and d.tenant.room.pg.id = :pgId")
    BigDecimal sumAmountDueDueBetween(@Param("startDate") LocalDate startDate,
                                      @Param("endDate") LocalDate endDate,
                                      @Param("pgId") Long pgId);
}