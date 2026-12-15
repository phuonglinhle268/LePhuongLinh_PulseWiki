package com.pulsewiki.auth.repository;

import com.pulsewiki.auth.model.entity.DepartmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DepartmentRepository extends JpaRepository<DepartmentEntity, UUID> {

    List<DepartmentEntity> findByOrgIdAndDeletedAtIsNullOrderByNameAsc(UUID orgId);

    boolean existsByOrgIdAndNameIgnoreCaseAndDeletedAtIsNull(UUID orgId, String name);
}
