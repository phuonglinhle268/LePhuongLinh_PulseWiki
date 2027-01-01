package com.pulsewiki.platform.repository;

import com.pulsewiki.platform.model.entity.EnterpriseRequestEntity;
import com.pulsewiki.platform.model.enums.EnterpriseRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EnterpriseRequestRepository extends JpaRepository<EnterpriseRequestEntity, UUID> {

    List<EnterpriseRequestEntity> findAllByOrderByCreatedAtDesc();

    List<EnterpriseRequestEntity> findByStatusOrderByCreatedAtDesc(EnterpriseRequestStatus status);

    List<EnterpriseRequestEntity> findByOrgIdOrderByCreatedAtDesc(UUID orgId);

    boolean existsByOrgIdAndStatus(UUID orgId, EnterpriseRequestStatus status);

    long countByStatus(EnterpriseRequestStatus status);
}
