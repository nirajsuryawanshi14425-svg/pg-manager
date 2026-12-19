package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.Invitation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InvitationRepository extends JpaRepository<Invitation, Long> {

    Optional<Invitation> findByTokenHash(String tokenHash);

    List<Invitation> findByUserId(Long userId);

    List<Invitation> findByUserIdAndUsedAtIsNull(Long userId);
}