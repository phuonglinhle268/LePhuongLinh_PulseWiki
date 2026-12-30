package com.pulsewiki.auth.repository;

import com.pulsewiki.auth.model.entity.JoinRequestEntity;
import com.pulsewiki.auth.model.enums.JoinRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JoinRequestRepository extends JpaRepository<JoinRequestEntity, UUID> {

    List<JoinRequestEntity> findByOrgIdOrderByCreatedAtDesc(UUID orgId);

    List<JoinRequestEntity> findByOrgIdAndStatusOrderByCreatedAtDesc(UUID orgId, JoinRequestStatus status);

    Optional<JoinRequestEntity> findByIdAndOrgId(UUID id, UUID orgId);

    boolean existsByOrgIdAndEmailIgnoreCaseAndStatus(UUID orgId, String email, JoinRequestStatus status);
}
