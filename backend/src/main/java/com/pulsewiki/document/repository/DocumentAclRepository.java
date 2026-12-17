package com.pulsewiki.document.repository;

import com.pulsewiki.document.model.entity.DocumentAclEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Kho lưu trữ JPA cho bảng {@code document_acl}.
 */
public interface DocumentAclRepository extends JpaRepository<DocumentAclEntity, UUID> {

    List<DocumentAclEntity> findByDocumentIdOrderByCreatedAtAsc(UUID documentId);

    void deleteByDocumentId(UUID documentId);
}
