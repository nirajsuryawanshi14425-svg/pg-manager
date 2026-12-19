package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.RolePermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RolePermissionRepository extends JpaRepository<RolePermission, Long> {

    List<RolePermission> findByPgId(Long pgId);
}