package com.pulsewiki.document.repository;

import com.pulsewiki.document.model.entity.DocumentVersionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Kho lưu trữ JPA cho bảng {@code document_versions}.
 */
public interface DocumentVersionRepository extends JpaRepository<DocumentVersionEntity, UUID> {

    List<DocumentVersionEntity> findByDocumentIdOrderByVersionNumberDesc(UUID documentId);

    Optional<DocumentVersionEntity> findTopByDocumentIdOrderByVersionNumberDesc(UUID documentId);
}
