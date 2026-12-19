package com.pgmangement1.pg_manager.repository;


import com.pgmangement1.pg_manager.entity.Pg;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PgRepository extends JpaRepository<Pg, Long> {

    List<Pg> findAllByOrderByNameAsc();

    Optional<Pg> findFirstByOrderByIdAsc();

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
