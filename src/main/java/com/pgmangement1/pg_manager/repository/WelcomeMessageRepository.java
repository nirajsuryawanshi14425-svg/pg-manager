package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.WelcomeMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WelcomeMessageRepository extends JpaRepository<WelcomeMessage, Long> {

    List<WelcomeMessage> findByTenantIdOrderByVersionDesc(Long tenantId);

    Optional<WelcomeMessage> findFirstByTenantIdOrderByVersionDesc(Long tenantId);

    long countByTenantId(Long tenantId);
}
