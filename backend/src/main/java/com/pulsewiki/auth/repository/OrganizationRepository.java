package com.pulsewiki.auth.repository;

import com.pulsewiki.auth.model.entity.OrganizationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface OrganizationRepository extends JpaRepository<OrganizationEntity, UUID> {

    boolean existsBySlug(String slug);

    boolean existsByJoinCode(String joinCode);

    Optional<OrganizationEntity> findByJoinCodeIgnoreCase(String joinCode);
}
