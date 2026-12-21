package com.pulsewiki.quality.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.request.PublishNewVersionRequest;
import com.pulsewiki.document.dto.response.DocumentVersionResponse;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.entity.DocumentVersionEntity;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.repository.DocumentRepository;
import com.pulsewiki.document.repository.DocumentVersionRepository;
import com.pulsewiki.document.service.DocumentAccessService;
import com.pulsewiki.document.service.DocumentVersionService;
import com.pulsewiki.idp.service.DocumentIndexingService;
import com.pulsewiki.quality.dto.request.ApproveProposalRequest;
import com.pulsewiki.quality.dto.request.BatchApproveProposalsRequest;
import com.pulsewiki.quality.dto.request.RejectProposalRequest;
import com.pulsewiki.quality.dto.response.BatchApproveResponse;
import com.pulsewiki.quality.dto.response.ChangeProposalResponse;
import com.pulsewiki.quality.model.entity.ChangeProposalEntity;
import com.pulsewiki.quality.model.enums.ProposalStatus;
import com.pulsewiki.quality.repository.ChangeProposalRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Dịch vụ xem xét &amp; phê duyệt {@code Change Proposal} (Human-in-the-loop — `UC-17`, `AT-06`, `KAN-43`):
 * <ul>
 *   <li>Chống duyệt nền cũ {@code STALE} ({@code base_version_id != current_version_id} → {@code 409 PROPOSAL_STALE}).</li>
 *   <li>Chống duyệt đồng thời bằng Optimistic Locking {@code lock_version} ({@code 409 DOC_LOCK_CONFLICT}).</li>
 *   <li>Khi duyệt: tạo phiên bản {@code CURRENT} mới, đánh dấu Proposal anh em {@code STALE},
 *       re-index vector ngoài transaction ({@code BR-CONS-01}) và ghi Audit Log.</li>
 * </ul>
 */
@Service
public class ChangeProposalService {

    private final ChangeProposalRepository changeProposalRepository;
    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository documentVersionRepository;
    private final DocumentAccessService documentAccessService;
    private final DocumentVersionService documentVersionService;
    private final DocumentIndexingService documentIndexingService;
    private final ProposalStateTxService proposalStateTxService;
    private final AuditEventService auditEventService;

    public ChangeProposalService(
            ChangeProposalRepository changeProposalRepository,
            DocumentRepository documentRepository,
            DocumentVersionRepository documentVersionRepository,
            DocumentAccessService documentAccessService,
            DocumentVersionService documentVersionService,
            DocumentIndexingService documentIndexingService,
            ProposalStateTxService proposalStateTxService,
            AuditEventService auditEventService
    ) {
        this.changeProposalRepository = changeProposalRepository;
        this.documentRepository = documentRepository;
        this.documentVersionRepository = documentVersionRepository;
        this.documentAccessService = documentAccessService;
        this.documentVersionService = documentVersionService;
        this.documentIndexingService = documentIndexingService;
        this.proposalStateTxService = proposalStateTxService;
        this.auditEventService = auditEventService;
    }

    /**
     * Liệt kê danh sách {@code Change Proposal} của công ty (mặc định lọc {@code PENDING} nếu không truyền status).
     */
    @Transactional(readOnly = true)
    public List<ChangeProposalResponse> listProposals(UserPrincipal principal, ProposalStatus status) {
        UUID orgId = documentAccessService.requireCompanyOrgId(principal);
        ProposalStatus targetStatus = status == null ? ProposalStatus.PENDING : status;
        return changeProposalRepository.findByOrgIdAndStatusOrderByCreatedAtDesc(orgId, targetStatus)
                .stream()
                .map(p -> {
                    String title = documentRepository.findByIdAndOrgIdAndDeletedAtIsNull(p.getDocumentId(), orgId)
                            .map(DocumentEntity::getTitle)
                            .orElse("Tài liệu");
                    return toResponse(p, title);
                })
                .toList();
    }

    /**
     * Phê duyệt (`Approve` / `Edit & Approve`) một {@code Change Proposal}, chống nền cũ {@code STALE} (`AT-06`).
     */
    public ChangeProposalResponse approve(
            UserPrincipal principal,
            UUID proposalId,
            ApproveProposalRequest request
    ) {
        ApprovedOutcome outcome = approveInTx(principal, proposalId, request);
        // Tách bước Embedding/Re-index ra ngoài DB Transaction (BR-CONS-01)
        if (outcome.aiIndexable()) {
            documentIndexingService.indexOutsideTx(
                    outcome.documentId(),
                    outcome.newVersionId(),
                    outcome.finalContent()
            );
        }
        return outcome.response();
    }

    @Transactional
    protected ApprovedOutcome approveInTx(
            UserPrincipal principal,
            UUID proposalId,
            ApproveProposalRequest request
    ) {
        UUID orgId = documentAccessService.requireCompanyOrgId(principal);
        ChangeProposalEntity proposal = changeProposalRepository.findByIdAndOrgId(proposalId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy Change Proposal."
                ));

        DocumentEntity doc = documentAccessService.loadActiveDocumentInOrg(proposal.getDocumentId(), orgId);
        documentAccessService.assertCanManageGovernance(principal, doc);

        if (proposal.getStatus() == ProposalStatus.STALE) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "PROPOSAL_STALE",
                    "Proposal đã cũ so với phiên bản hiện hành. Vui lòng tái đối chiếu trước khi duyệt."
            );
        }
        if (proposal.getStatus() != ProposalStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "BAD_REQUEST",
                    "Chỉ có thể duyệt Proposal đang ở trạng thái PENDING."
            );
        }
        if (request != null && request.expectedLockVersion() != null
                && !Objects.equals(request.expectedLockVersion(), proposal.getLockVersion())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DOC_LOCK_CONFLICT",
                    "Proposal đã được xử lý bởi người khác. Vui lòng tải lại.",
                    Map.of("currentLockVersion", proposal.getLockVersion())
            );
        }

        // Kiểm tra nhất quán nền phiên bản (BR-CONS-03 / AT-06)
        if (!Objects.equals(proposal.getBaseVersionId(), doc.getCurrentVersionId())) {
            proposalStateTxService.markStale(proposal.getId());
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "PROPOSAL_STALE",
                    "Tài liệu gốc đã được cập nhật sang phiên bản mới. Proposal đã chuyển sang STALE."
            );
        }

        String finalContent = resolveApprovedContent(doc, proposal, request);
        DocumentVersionResponse newVersion = documentVersionService.createNewVersion(
                principal,
                doc.getId(),
                new PublishNewVersionRequest(
                        doc.getLockVersion(),
                        finalContent,
                        "Phê duyệt Change Proposal: " + proposal.getReason(),
                        null,
                        true
                )
        );

        Instant now = Instant.now();
        proposal.setStatus(ProposalStatus.APPROVED);
        proposal.setReviewedBy(principal.userId());
        proposal.setReviewedAt(now);
        proposal.setReviewNote(request == null ? null : request.reviewNote());
        ChangeProposalEntity savedProposal = changeProposalRepository.save(proposal);

        // Đánh dấu mọi Proposal PENDING khác trên cùng tài liệu sang STALE
        List<ChangeProposalEntity> siblings = changeProposalRepository.findByDocumentIdAndStatus(
                doc.getId(), ProposalStatus.PENDING
        );
        for (ChangeProposalEntity sibling : siblings) {
            if (!Objects.equals(sibling.getId(), savedProposal.getId())) {
                sibling.setStatus(ProposalStatus.STALE);
                changeProposalRepository.save(sibling);
            }
        }

        auditEventService.record(
                orgId,
                principal.userId(),
                "APPROVE_PROPOSAL",
                "CHANGE_PROPOSAL",
                savedProposal.getId(),
                Map.of("documentId", doc.getId().toString(), "newVersionId", newVersion.id().toString())
        );

        return new ApprovedOutcome(
                toResponse(savedProposal, doc.getTitle()),
                doc.getId(),
                newVersion.id(),
                finalContent,
                doc.isAiIndexable()
        );
    }

    /**
     * Duyệt hàng loạt danh sách Proposal (`POST /api/v1/triage/batch-approve`).
     */
    public BatchApproveResponse batchApprove(UserPrincipal principal, BatchApproveProposalsRequest request) {
        List<UUID> approvedIds = new ArrayList<>();
        List<BatchApproveResponse.SkippedProposalItem> skipped = new ArrayList<>();

        for (UUID proposalId : request.proposalIds()) {
            try {
                approve(principal, proposalId, new ApproveProposalRequest(null, null, request.reviewNote()));
                approvedIds.add(proposalId);
            } catch (ApiException ex) {
                skipped.add(new BatchApproveResponse.SkippedProposalItem(
                        proposalId,
                        ex.getErrorCode(),
                        ex.getMessage()
                ));
            }
        }
        return new BatchApproveResponse(approvedIds, skipped);
    }

    /**
     * Từ chối {@code Change Proposal} (`POST /api/v1/change-proposals/{id}/reject`).
     */
    @Transactional
    public ChangeProposalResponse reject(
            UserPrincipal principal,
            UUID proposalId,
            RejectProposalRequest request
    ) {
        UUID orgId = documentAccessService.requireCompanyOrgId(principal);
        ChangeProposalEntity proposal = changeProposalRepository.findByIdAndOrgId(proposalId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy Change Proposal."
                ));

        DocumentEntity doc = documentAccessService.loadActiveDocumentInOrg(proposal.getDocumentId(), orgId);
        documentAccessService.assertCanManageGovernance(principal, doc);

        if (proposal.getStatus() != ProposalStatus.PENDING && proposal.getStatus() != ProposalStatus.STALE) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "BAD_REQUEST",
                    "Không thể từ chối Proposal đã được xử lý trước đó."
            );
        }
        if (request.expectedLockVersion() != null
                && !Objects.equals(request.expectedLockVersion(), proposal.getLockVersion())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DOC_LOCK_CONFLICT",
                    "Proposal đã được xử lý bởi người khác. Vui lòng tải lại."
            );
        }

        Instant now = Instant.now();
        proposal.setStatus(ProposalStatus.REJECTED);
        proposal.setReviewedBy(principal.userId());
        proposal.setReviewedAt(now);
        proposal.setReviewNote(request.reviewNote().trim());
        ChangeProposalEntity saved = changeProposalRepository.save(proposal);

        long remainingPending = changeProposalRepository.countByDocumentIdAndStatus(doc.getId(), ProposalStatus.PENDING);
        if (remainingPending == 0 && doc.getStatus() == DocumentStatus.CONFLICT) {
            boolean reviewOverdue = doc.getNextReviewAt() != null && doc.getNextReviewAt().isBefore(now);
            doc.setStatus(reviewOverdue ? DocumentStatus.NEEDS_REVIEW : DocumentStatus.VERIFIED);
            doc.setUpdatedAt(now);
            documentRepository.save(doc);
        }

        auditEventService.record(
                orgId,
                principal.userId(),
                "REJECT_PROPOSAL",
                "CHANGE_PROPOSAL",
                saved.getId(),
                Map.of("documentId", doc.getId().toString())
        );

        return toResponse(saved, doc.getTitle());
    }

    /**
     * Tái đối chiếu Proposal đang {@code STALE} lên {@code current_version_id} mới nhất của tài liệu (`UC-17`).
     */
    @Transactional
    public ChangeProposalResponse recheck(UserPrincipal principal, UUID proposalId) {
        UUID orgId = documentAccessService.requireCompanyOrgId(principal);
        ChangeProposalEntity proposal = changeProposalRepository.findByIdAndOrgId(proposalId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy Change Proposal."
                ));

        DocumentEntity doc = documentAccessService.loadActiveDocumentInOrg(proposal.getDocumentId(), orgId);
        documentAccessService.assertCanManageGovernance(principal, doc);

        if (doc.getCurrentVersionId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Tài liệu chưa có phiên bản hiện hành.");
        }

        proposal.setBaseVersionId(doc.getCurrentVersionId());
        if (proposal.getStatus() == ProposalStatus.STALE) {
            proposal.setStatus(ProposalStatus.PENDING);
        }
        ChangeProposalEntity saved = changeProposalRepository.save(proposal);

        auditEventService.record(
                orgId,
                principal.userId(),
                "RECHECK_PROPOSAL",
                "CHANGE_PROPOSAL",
                saved.getId(),
                Map.of("documentId", doc.getId().toString(), "baseVersionId", doc.getCurrentVersionId().toString())
        );

        return toResponse(saved, doc.getTitle());
    }

    private String resolveApprovedContent(
            DocumentEntity doc,
            ChangeProposalEntity proposal,
            ApproveProposalRequest request
    ) {
        if (request != null && request.editedContent() != null && !request.editedContent().isBlank()) {
            return request.editedContent();
        }
        String currentContent = doc.getCurrentVersionId() == null
                ? ""
                : documentVersionRepository.findByIdAndDocumentId(doc.getCurrentVersionId(), doc.getId())
                        .map(DocumentVersionEntity::getContentMarkdown)
                        .orElse("");

        String before = proposal.getDiffBefore() == null ? "" : proposal.getDiffBefore();
        String after = proposal.getDiffAfter() == null ? "" : proposal.getDiffAfter();
        if (!before.isBlank() && currentContent.contains(before)) {
            return currentContent.replace(before, after);
        }
        if (currentContent.isBlank()) {
            return after;
        }
        return after.isBlank() ? currentContent : currentContent + "\n\n" + after;
    }

    private static ChangeProposalResponse toResponse(ChangeProposalEntity p, String docTitle) {
        return new ChangeProposalResponse(
                p.getId(),
                p.getDocumentId(),
                docTitle,
                p.getBaseVersionId(),
                p.getSourceDocumentId(),
                p.getProposalType(),
                p.getReason(),
                p.getDiffBefore(),
                p.getDiffAfter(),
                p.getStatus(),
                p.getLockVersion(),
                p.getReviewedBy(),
                p.getReviewNote(),
                p.getCreatedAt(),
                p.getReviewedAt()
        );
    }

    private record ApprovedOutcome(
            ChangeProposalResponse response,
            UUID documentId,
            UUID newVersionId,
            String finalContent,
            boolean aiIndexable
    ) {
    }
}
