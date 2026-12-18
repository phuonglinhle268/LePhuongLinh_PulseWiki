package com.pulsewiki.document.repository;

import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.IndexStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Kho lưu trữ JPA cho bảng {@code documents}, luôn gắn chặt phạm vi {@code orgId} (BR-SEC-01).
 */
public interface DocumentRepository extends JpaRepository<DocumentEntity, UUID> {

    Optional<DocumentEntity> findByIdAndOrgIdAndDeletedAtIsNull(UUID id, UUID orgId);

    List<DocumentEntity> findByOrgIdAndDeletedAtIsNullOrderByUpdatedAtDesc(UUID orgId);

    long countByOrgIdAndStatusNot(UUID orgId, DocumentStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DocumentEntity d SET d.currentVersionId = :versionId WHERE d.id = :documentId")
    void linkInitialVersion(@Param("documentId") UUID documentId, @Param("versionId") UUID versionId);

    /**
     * Cập nhật {@code index_status} trong TX2 mà không làm tăng {@code lock_version} của người dùng.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DocumentEntity d SET d.indexStatus = :indexStatus, d.updatedAt = :updatedAt "
            + "WHERE d.id = :documentId AND d.deletedAt IS NULL AND d.currentVersionId = :versionId")
    int updateIndexStatusIfCurrentVersion(
            @Param("documentId") UUID documentId,
            @Param("versionId") UUID versionId,
            @Param("indexStatus") IndexStatus indexStatus,
            @Param("updatedAt") Instant updatedAt
    );
}
