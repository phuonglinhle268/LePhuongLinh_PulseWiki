package com.pulsewiki.document.repository;

import com.pulsewiki.document.model.entity.DocumentVersionEntity;
import com.pulsewiki.document.model.enums.VersionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Kho lưu trữ JPA cho bảng {@code document_versions}.
 */
public interface DocumentVersionRepository extends JpaRepository<DocumentVersionEntity, UUID> {

    List<DocumentVersionEntity> findByDocumentIdOrderByVersionNumberDesc(UUID documentId);

    Optional<DocumentVersionEntity> findTopByDocumentIdOrderByVersionNumberDesc(UUID documentId);

    Optional<DocumentVersionEntity> findByIdAndDocumentId(UUID id, UUID documentId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DocumentVersionEntity v SET v.versionStatus = :supersededStatus "
            + "WHERE v.documentId = :documentId AND v.versionStatus = :currentStatus")
    int markCurrentVersionsSuperseded(
            @Param("documentId") UUID documentId,
            @Param("currentStatus") VersionStatus currentStatus,
            @Param("supersededStatus") VersionStatus supersededStatus
    );
}
