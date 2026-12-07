package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TenantRepository extends JpaRepository<Tenant, Long> {

    List<Tenant> findByLeaveDateIsNull();

    List<Tenant> findByLeaveDateIsNotNullOrderByLeaveDateDesc();

    List<Tenant> findByRoomIdAndLeaveDateIsNull(Long roomId);

    long countByRoomIdAndLeaveDateIsNull(Long roomId);

}
