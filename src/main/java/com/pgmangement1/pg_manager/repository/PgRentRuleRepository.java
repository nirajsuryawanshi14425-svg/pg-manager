package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.PgRentRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PgRentRuleRepository extends JpaRepository<PgRentRule, Long> {

    List<PgRentRule> findByPgIdOrderByEffectiveFromDescIdDesc(Long pgId);

    Optional<PgRentRule> findFirstByPgIdOrderByIdDesc(Long pgId);
}