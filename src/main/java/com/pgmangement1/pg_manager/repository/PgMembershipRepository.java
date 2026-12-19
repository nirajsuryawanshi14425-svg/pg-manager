package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.PgMembership;
import com.pgmangement1.pg_manager.security.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PgMembershipRepository extends JpaRepository<PgMembership, Long> {

    List<PgMembership> findByUserIdOrderByPgNameAsc(Long userId);

    List<PgMembership> findByPgIdOrderByUserFullNameAsc(Long pgId);

    Optional<PgMembership> findByUserIdAndPgId(Long userId, Long pgId);

    boolean existsByUserIdAndRole(Long userId, Role role);
}