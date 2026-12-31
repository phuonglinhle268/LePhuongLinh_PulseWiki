package com.pulsewiki.auth.repository;

import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    Optional<UserEntity> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<UserEntity> findByOrgIdOrderByCreatedAtDesc(UUID orgId);

    Optional<UserEntity> findByIdAndOrgId(UUID id, UUID orgId);

    long countByOrgIdAndStatus(UUID orgId, UserStatus status);

    long countByOrgIdAndRoleAndStatus(UUID orgId, Role role, UserStatus status);

    @Query(
            value = "SELECT ud.department_id FROM user_departments ud " +
                    "JOIN departments d ON d.id = ud.department_id " +
                    "WHERE ud.user_id = :userId AND d.deleted_at IS NULL",
            nativeQuery = true
    )
    List<UUID> findDepartmentIdsByUserId(@Param("userId") UUID userId);

    @Modifying
    @Query(value = "INSERT INTO user_departments (user_id, department_id) VALUES (:userId, :departmentId)", nativeQuery = true)
    void addUserToDepartment(@Param("userId") UUID userId, @Param("departmentId") UUID departmentId);

    @Modifying
    @Query(value = "DELETE FROM user_departments WHERE user_id = :userId", nativeQuery = true)
    void deleteUserDepartments(@Param("userId") UUID userId);

    @Query(
            value = "SELECT COUNT(*) FROM documents " +
                    "WHERE org_id = :orgId AND owner_id = :ownerId AND deleted_at IS NULL AND status <> 'DELETED'",
            nativeQuery = true
    )
    long countActiveOwnedDocuments(@Param("orgId") UUID orgId, @Param("ownerId") UUID ownerId);

    @Modifying
    @Query(
            value = "UPDATE documents SET owner_id = :newOwnerId, updated_at = NOW() " +
                    "WHERE org_id = :orgId AND owner_id = :oldOwnerId AND deleted_at IS NULL AND status <> 'DELETED'",
            nativeQuery = true
    )
    int reassignOwnedDocuments(
            @Param("orgId") UUID orgId,
            @Param("oldOwnerId") UUID oldOwnerId,
            @Param("newOwnerId") UUID newOwnerId
    );

    @Modifying
    @Query(
            value = "DELETE FROM document_acl WHERE grantee_type = 'USER' AND grantee_id = :userId",
            nativeQuery = true
    )
    void deleteUserDocumentAcls(@Param("userId") UUID userId);
}
