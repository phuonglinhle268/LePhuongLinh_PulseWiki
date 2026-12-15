package com.pulsewiki.billing.repository;

import com.pulsewiki.billing.model.entity.SubscriptionEntity;
import com.pulsewiki.billing.model.enums.SubscriptionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository extends JpaRepository<SubscriptionEntity, UUID> {

    Optional<SubscriptionEntity> findTopByOrgIdAndStatusOrderByUpdatedAtDesc(UUID orgId, SubscriptionStatus status);
}
