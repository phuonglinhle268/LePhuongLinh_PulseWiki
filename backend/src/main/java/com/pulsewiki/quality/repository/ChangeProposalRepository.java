package com.pulsewiki.quality.repository;

import com.pulsewiki.quality.model.entity.ChangeProposalEntity;
import com.pulsewiki.quality.model.enums.ProposalStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Kho lưu trữ JPA cho bảng {@code change_proposals} (`KAN-42`, `KAN-43`).
 */
public interface ChangeProposalRepository extends JpaRepository<ChangeProposalEntity, UUID> {

    Optional<ChangeProposalEntity> findTopByDocumentIdAndSourceDocumentIdAndStatusOrderByCreatedAtDesc(
            UUID documentId,
            UUID sourceDocumentId,
            ProposalStatus status
    );

    Optional<ChangeProposalEntity> findByIdAndOrgId(UUID id, UUID orgId);

    List<ChangeProposalEntity> findByOrgIdAndStatusOrderByCreatedAtDesc(UUID orgId, ProposalStatus status);

    List<ChangeProposalEntity> findByDocumentIdAndStatus(UUID documentId, ProposalStatus status);

    long countByDocumentIdAndStatus(UUID documentId, ProposalStatus status);
}
