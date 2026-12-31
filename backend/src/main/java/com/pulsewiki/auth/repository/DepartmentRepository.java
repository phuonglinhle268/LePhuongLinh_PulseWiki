package com.pulsewiki.auth.repository;

import com.pulsewiki.auth.model.entity.DepartmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DepartmentRepository extends JpaRepository<DepartmentEntity, UUID> {

    List<DepartmentEntity> findByOrgIdAndDeletedAtIsNullOrderByNameAsc(UUID orgId);

    List<DepartmentEntity> findByOrgIdAndDeletedAtIsNullOrderByCreatedAtDesc(UUID orgId);

    Optional<DepartmentEntity> findByIdAndOrgIdAndDeletedAtIsNull(UUID id, UUID orgId);

    List<DepartmentEntity> findByOrgIdAndIdInAndDeletedAtIsNull(UUID orgId, Collection<UUID> ids);

    long countByOrgIdAndDeletedAtIsNull(UUID orgId);

    boolean existsByOrgIdAndNameIgnoreCase(UUID orgId, String name);

    boolean existsByOrgIdAndNameIgnoreCaseAndIdNot(UUID orgId, String name, UUID id);

    @Query(
            value = "SELECT COUNT(*) FROM documents " +
                    "WHERE org_id = :orgId AND department_id = :departmentId AND deleted_at IS NULL AND status <> 'DELETED'",
            nativeQuery = true
    )
    long countActiveDocuments(@Param("orgId") UUID orgId, @Param("departmentId") UUID departmentId);
}
