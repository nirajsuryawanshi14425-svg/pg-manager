package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TenantRepository extends JpaRepository<Tenant, Long> {

    /** All current tenants of every PG (used for rent generation and duplicate checks). */
    List<Tenant> findByLeaveDateIsNull();

    List<Tenant> findByRoomPgIdAndLeaveDateIsNull(Long pgId);

    List<Tenant> findByRoomPgIdAndLeaveDateIsNotNullOrderByLeaveDateDesc(Long pgId);

    List<Tenant> findByRoomPgId(Long pgId);

    List<Tenant> findByRoomIdAndLeaveDateIsNull(Long roomId);

    long countByRoomIdAndLeaveDateIsNull(Long roomId);

    long countByRoomPgIdAndLeaveDateIsNull(Long pgId);

    /** [roomId, number of current tenants] for the rooms of a PG that have at least one. */
    @Query("select t.room.id, count(t) from Tenant t "
            + "where t.room.pg.id = :pgId and t.leaveDate is null group by t.room.id")
    List<Object[]> countCurrentPerRoom(@Param("pgId") Long pgId);
}