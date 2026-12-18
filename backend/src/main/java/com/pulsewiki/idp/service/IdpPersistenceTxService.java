package com.pulsewiki.idp.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.dto.response.PiiFlagResponse;
import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.dto.response.OrgSettingsResponse;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.OrgSettingsService;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.entity.DocumentVersionEntity;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.IndexStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.document.model.enums.VersionStatus;
import com.pulsewiki.document.repository.DocumentChunkCleanupRepository;
import com.pulsewiki.document.repository.DocumentRepository;
import com.pulsewiki.document.repository.DocumentVersionRepository;
import com.pulsewiki.document.service.DocumentAccessService;
import com.pulsewiki.document.service.FileStorageService;
import com.pulsewiki.idp.dto.request.IdpCommitAction;
import com.pulsewiki.idp.dto.request.IdpCommitRequest;
import com.pulsewiki.idp.dto.response.DocumentChunkDraft;
import com.pulsewiki.idp.repository.DocumentChunkRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Dịch vụ thực thi các giao dịch CSDL ngắn ({@code TX1} và {@code TX2}) cho luồng Smart Upload IDP (KAN-31 / BR-CONS-01):
 * - {@code TX1}: Lưu tài liệu/phiên bản với {@code index_status = PENDING} (hoặc {@code SKIPPED}) rồi commit ngay.
 * - {@code TX2}: Xóa chunk cũ của bản {@code SUPERSEDED}, chèn chunk mới + vector vào {@code document_chunks}
 *   và cập nhật {@code index_status = INDEXED} (hoặc {@code FAILED} nếu AI lỗi/timeout).
 */
@Service
public class IdpPersistenceTxService {

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentChunkCleanupRepository chunkCleanupRepository;
    private final DocumentChunkRepository documentChunkRepository;
    private final DocumentAccessService accessService;
    private final DepartmentRepository departmentRepository;
    private final OrgSettingsService orgSettingsService;
    private final OrgQuotaService orgQuotaService;
    private final FileStorageService fileStorageService;
    private final PiiScannerService piiScannerService;
    private final AuditEventService auditEventService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public IdpPersistenceTxService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            DocumentChunkCleanupRepository chunkCleanupRepository,
            DocumentChunkRepository documentChunkRepository,
            DocumentAccessService accessService,
            DepartmentRepository departmentRepository,
            OrgSettingsService orgSettingsService,
            OrgQuotaService orgQuotaService,
            FileStorageService fileStorageService,
            PiiScannerService piiScannerService,
            AuditEventService auditEventService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.chunkCleanupRepository = chunkCleanupRepository;
        this.documentChunkRepository = documentChunkRepository;
        this.accessService = accessService;
        this.departmentRepository = departmentRepository;
        this.orgSettingsService = orgSettingsService;
        this.orgQuotaService = orgQuotaService;
        this.fileStorageService = fileStorageService;
        this.piiScannerService = piiScannerService;
        this.auditEventService = auditEventService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Kết quả sau khi commit TX1 của bước {@code POST /api/v1/idp/commit}. */
    public record Tx1CommitResult(
            UUID orgId,
            UUID documentId,
            UUID versionId,
            int versionNumber,
            String versionLabel,
            DocumentStatus documentStatus,
            VersionStatus versionStatus,
            IndexStatus indexStatus,
            boolean aiIndexable,
            Integer lockVersion,
            List<PiiFlagResponse> piiFlags,
            boolean shouldIndex,
            String contentMarkdown
    ) {
    }

    /** Kết quả sau khi commit TX1 của bước {@code POST /api/v1/documents/{id}/retry-index}. */
    public record Tx1RetryResult(
            UUID orgId,
            UUID documentId,
            UUID versionId,
            String contentMarkdown
    ) {
    }

    /**
     * TX1 (ngắn): Xác thực quyền, kiểm tra tệp lưu trữ theo {@code orgId}, quét PII cục bộ,
     * lưu {@code DocumentEntity} & {@code DocumentVersionEntity} với {@code index_status = PENDING/SKIPPED}.
     */
    @Transactional
    public Tx1CommitResult tx1CommitDocumentAndPending(UserPrincipal principal, IdpCommitRequest request) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        if (principal.role() == Role.VIEWER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Vai trò VIEWER không có quyền lưu tài liệu từ Smart Upload."
            );
        }

        boolean publish = Boolean.TRUE.equals(request.publish());
        if (publish && principal.role() == Role.EDITOR) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Vai trò EDITOR chỉ được lưu bản nháp (DRAFT), không thể tự xuất bản chính thức."
            );
        }

        if (departmentRepository.findByIdAndOrgIdAndDeletedAtIsNull(request.departmentId(), orgId).isEmpty()) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "DEPARTMENT_NOT_FOUND",
                    "Không tìm thấy phòng ban mục tiêu trong tổ chức."
            );
        }

        // Bảo vệ đa tenant: storageKey bắt buộc phải thuộc thư mục orgId của người dùng
        String storageKey = request.storageKey().trim();
        if (!storageKey.startsWith(orgId + "/")) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Không có quyền sử dụng tệp lưu trữ ngoài phạm vi tổ chức hiện tại."
            );
        }
        byte[] storedBytes = fileStorageService.readBytes(storageKey);
        String contentHash = computeSha256Hex(storedBytes);

        // Quét PII cục bộ trước khi lưu & quyết định cờ ai_indexable
        OrgSettingsResponse orgSettings = orgSettingsService.getSettings(principal);
        String combinedForPii = request.title().trim() + "\n" + request.contentMarkdown();
        PiiScanResult piiScan = piiScannerService.scanAndEnforce(combinedForPii, orgSettings.piiPolicy());

        SecurityLevel requestedSecurity = request.securityLevel() != null
                ? request.securityLevel()
                : SecurityLevel.DEPARTMENT;
        SecurityLevel effectiveSecurity = piiScan.forceRestricted()
                ? SecurityLevel.RESTRICTED
                : requestedSecurity;
        boolean effectiveAiIndexable = !piiScan.forceRestricted()
                && (request.aiIndexable() == null || request.aiIndexable());
        DocType docType = request.docType() != null ? request.docType() : DocType.SOP;
        List<String> tags = request.tags() != null ? request.tags() : List.of();
        Instant now = clock.instant();

        if (request.action() == IdpCommitAction.CREATE_NEW) {
            return commitCreateNew(
                    principal, orgId, request, storageKey, contentHash,
                    orgSettings, piiScan, effectiveSecurity, effectiveAiIndexable,
                    docType, tags, publish, now
            );
        }

        return commitUpdateVersion(
                principal, orgId, request, storageKey, contentHash,
                orgSettings, piiScan, effectiveSecurity, effectiveAiIndexable,
                docType, tags, publish, now
        );
    }

    /**
     * TX1 (ngắn) cho {@code retry-index}: Kiểm tra quyền và đặt trạng thái {@code index_status = PENDING}.
     */
    @Transactional
    public Tx1RetryResult tx1PrepareRetryIndex(UserPrincipal principal, UUID documentId) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanEdit(principal, doc);

        if (!doc.isAiIndexable()
                || doc.getCurrentVersionId() == null
                || doc.getStatus() == DocumentStatus.DRAFT
                || doc.getStatus() == DocumentStatus.ARCHIVED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DOC_NOT_INDEXABLE",
                    "Tài liệu chưa xuất bản, đang lưu trữ hoặc đã tắt lập chỉ mục AI nên không thể chạy lại chỉ mục."
            );
        }

        DocumentVersionEntity currentVersion = versionRepository
                .findByIdAndDocumentId(doc.getCurrentVersionId(), doc.getId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "VERSION_NOT_FOUND",
                        "Không tìm thấy phiên bản hiện hành của tài liệu."
                ));

        doc.setIndexStatus(IndexStatus.PENDING);
        doc.setUpdatedAt(clock.instant());
        documentRepository.save(doc);

        return new Tx1RetryResult(
                orgId,
                doc.getId(),
                currentVersion.getId(),
                currentVersion.getContentMarkdown()
        );
    }

    /**
     * TX2 (ngắn): Xóa toàn bộ chunk cũ của tài liệu (bản {@code SUPERSEDED}), chèn chunks mới của bản {@code CURRENT}
     * và chuyển {@code index_status = INDEXED}.
     */
    @Transactional
    public int tx2CompleteIndexing(
            UUID documentId,
            UUID versionId,
            List<DocumentChunkDraft> chunks,
            List<float[]> embeddings
    ) {
        chunkCleanupRepository.deleteByDocumentId(documentId);
        int inserted = documentChunkRepository.insertChunks(documentId, versionId, chunks, embeddings);

        int updated = documentRepository.updateIndexStatusIfCurrentVersion(
                documentId,
                versionId,
                IndexStatus.INDEXED,
                clock.instant()
        );
        return updated > 0 ? inserted : 0;
    }

    /**
     * TX2 (ngắn) khi AI Embedding lỗi/timeout: cập nhật {@code index_status = FAILED} để người dùng bấm Retry.
     */
    @Transactional
    public void tx2MarkIndexFailed(UUID documentId, UUID versionId) {
        documentRepository.updateIndexStatusIfCurrentVersion(
                documentId,
                versionId,
                IndexStatus.FAILED,
                clock.instant()
        );
    }

    private Tx1CommitResult commitCreateNew(
            UserPrincipal principal,
            UUID orgId,
            IdpCommitRequest request,
            String storageKey,
            String contentHash,
            OrgSettingsResponse orgSettings,
            PiiScanResult piiScan,
            SecurityLevel effectiveSecurity,
            boolean effectiveAiIndexable,
            DocType docType,
            List<String> tags,
            boolean publish,
            Instant now
    ) {
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long activeCount = documentRepository.countByOrgIdAndStatusNot(orgId, DocumentStatus.ARCHIVED);
        if (activeCount >= limits.maxDocuments()) {
            throw new ApiException(
                    HttpStatus.PAYMENT_REQUIRED,
                    "QUOTA_DOCUMENTS_EXCEEDED",
                    "Tổ chức đã đạt giới hạn tối đa " + limits.maxDocuments() + " tài liệu của gói hiện tại."
            );
        }

        int reviewCycleDays = request.reviewCycleDays() != null
                ? request.reviewCycleDays()
                : orgSettings.reviewCycleDays();
        boolean shouldIndex = publish && effectiveAiIndexable;

        DocumentEntity doc = new DocumentEntity();
        doc.setOrgId(orgId);
        doc.setDepartmentId(request.departmentId());
        doc.setOwnerId(principal.userId());
        doc.setTitle(request.title().trim());
        doc.setDocType(docType);
        doc.setStatus(publish ? DocumentStatus.VERIFIED : DocumentStatus.DRAFT);
        doc.setSecurityLevel(effectiveSecurity);
        doc.setAiIndexable(effectiveAiIndexable);
        doc.setIndexStatus(shouldIndex ? IndexStatus.PENDING : IndexStatus.SKIPPED);
        doc.setEffectiveDate(request.effectiveDate());
        doc.setExpiryDate(request.expiryDate());
        doc.setReviewCycleDays(reviewCycleDays);
        if (publish) {
            doc.setVerifiedAt(now);
            doc.setNextReviewAt(now.plus(reviewCycleDays, ChronoUnit.DAYS));
        }
        doc.setTagsJsonb(serializeJson(tags, "[]"));
        doc.setUpdatedAt(now);
        DocumentEntity savedDoc = documentRepository.saveAndFlush(doc);

        DocumentVersionEntity version = new DocumentVersionEntity();
        version.setDocumentId(savedDoc.getId());
        version.setVersionNumber(1);
        version.setVersionLabel("v1.0");
        version.setVersionStatus(publish ? VersionStatus.CURRENT : VersionStatus.DRAFT);
        version.setContentMarkdown(request.contentMarkdown());
        version.setFileStorageKey(storageKey);
        version.setContentHash(contentHash);
        version.setAiSummary(trimOrNull(request.aiSummary()));
        version.setPiiFlagsJsonb(serializeJson(piiScan.flags(), "[]"));
        version.setChangeNote(trimOrNull(request.changeNote()) != null
                ? request.changeNote().trim()
                : "Nhập từ Smart Upload IDP");
        version.setCreatedBy(principal.userId());
        version.setCreatedAt(now);
        DocumentVersionEntity savedVersion = versionRepository.saveAndFlush(version);

        documentRepository.linkInitialVersion(savedDoc.getId(), savedVersion.getId());

        auditEventService.record(
                orgId,
                principal.userId(),
                "IDP_COMMIT_CREATE",
                "DOCUMENT",
                savedDoc.getId(),
                Map.of(
                        "versionLabel", savedVersion.getVersionLabel(),
                        "publish", publish,
                        "aiIndexable", effectiveAiIndexable,
                        "piiCount", piiScan.flags().size()
                )
        );

        return new Tx1CommitResult(
                orgId,
                savedDoc.getId(),
                savedVersion.getId(),
                savedVersion.getVersionNumber(),
                savedVersion.getVersionLabel(),
                savedDoc.getStatus(),
                savedVersion.getVersionStatus(),
                savedDoc.getIndexStatus(),
                effectiveAiIndexable,
                savedDoc.getLockVersion(),
                piiScan.flags(),
                shouldIndex,
                request.contentMarkdown()
        );
    }

    private Tx1CommitResult commitUpdateVersion(
            UserPrincipal principal,
            UUID orgId,
            IdpCommitRequest request,
            String storageKey,
            String contentHash,
            OrgSettingsResponse orgSettings,
            PiiScanResult piiScan,
            SecurityLevel effectiveSecurity,
            boolean effectiveAiIndexable,
            DocType docType,
            List<String> tags,
            boolean publish,
            Instant now
    ) {
        if (request.targetDocumentId() == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Hành động UPDATE_VERSION bắt buộc phải truyền targetDocumentId."
            );
        }

        DocumentEntity doc = accessService.loadActiveDocumentInOrg(request.targetDocumentId(), orgId);
        accessService.assertCanEdit(principal, doc);

        if (request.expectedLockVersion() != null
                && !Objects.equals(doc.getLockVersion(), request.expectedLockVersion())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DOC_LOCK_CONFLICT",
                    "Tài liệu đã được người khác cập nhật trước đó. Vui lòng tải lại dữ liệu mới nhất."
            );
        }

        int nextVersionNumber = versionRepository.findTopByDocumentIdOrderByVersionNumberDesc(doc.getId())
                .map(v -> v.getVersionNumber() + 1)
                .orElse(1);

        if (publish) {
            versionRepository.markCurrentVersionsSuperseded(
                    doc.getId(),
                    VersionStatus.CURRENT,
                    VersionStatus.SUPERSEDED
            );
        }

        DocumentVersionEntity newVersion = new DocumentVersionEntity();
        newVersion.setDocumentId(doc.getId());
        newVersion.setVersionNumber(nextVersionNumber);
        newVersion.setVersionLabel("v" + nextVersionNumber + ".0");
        newVersion.setVersionStatus(publish ? VersionStatus.CURRENT : VersionStatus.DRAFT);
        newVersion.setContentMarkdown(request.contentMarkdown());
        newVersion.setFileStorageKey(storageKey);
        newVersion.setContentHash(contentHash);
        newVersion.setAiSummary(trimOrNull(request.aiSummary()));
        newVersion.setPiiFlagsJsonb(serializeJson(piiScan.flags(), "[]"));
        newVersion.setChangeNote(trimOrNull(request.changeNote()) != null
                ? request.changeNote().trim()
                : "Cập nhật phiên bản mới từ Smart Upload IDP");
        newVersion.setCreatedBy(principal.userId());
        newVersion.setCreatedAt(now);
        DocumentVersionEntity savedVersion = versionRepository.saveAndFlush(newVersion);

        boolean shouldIndex = publish && effectiveAiIndexable;
        int reviewCycleDays = request.reviewCycleDays() != null
                ? request.reviewCycleDays()
                : doc.getReviewCycleDays();

        if (publish) {
            doc.setCurrentVersionId(savedVersion.getId());
            doc.setTitle(request.title().trim());
            doc.setDocType(docType);
            doc.setSecurityLevel(effectiveSecurity);
            doc.setAiIndexable(effectiveAiIndexable);
            doc.setStatus(DocumentStatus.VERIFIED);
            doc.setIndexStatus(shouldIndex ? IndexStatus.PENDING : IndexStatus.SKIPPED);
            doc.setEffectiveDate(request.effectiveDate() != null ? request.effectiveDate() : doc.getEffectiveDate());
            doc.setExpiryDate(request.expiryDate() != null ? request.expiryDate() : doc.getExpiryDate());
            doc.setReviewCycleDays(reviewCycleDays);
            doc.setVerifiedAt(now);
            doc.setNextReviewAt(now.plus(reviewCycleDays, ChronoUnit.DAYS));
            doc.setTagsJsonb(serializeJson(tags, doc.getTagsJsonb()));
        } else if (!effectiveAiIndexable) {
            doc.setAiIndexable(false);
            doc.setSecurityLevel(SecurityLevel.RESTRICTED);
            doc.setIndexStatus(IndexStatus.SKIPPED);
            chunkCleanupRepository.deleteByDocumentId(doc.getId());
        }
        doc.setUpdatedAt(now);
        DocumentEntity savedDoc = documentRepository.saveAndFlush(doc);

        auditEventService.record(
                orgId,
                principal.userId(),
                "IDP_COMMIT_UPDATE_VERSION",
                "DOCUMENT",
                savedDoc.getId(),
                Map.of(
                        "versionLabel", savedVersion.getVersionLabel(),
                        "publish", publish,
                        "aiIndexable", effectiveAiIndexable,
                        "piiCount", piiScan.flags().size()
                )
        );

        return new Tx1CommitResult(
                orgId,
                savedDoc.getId(),
                savedVersion.getId(),
                savedVersion.getVersionNumber(),
                savedVersion.getVersionLabel(),
                savedDoc.getStatus(),
                savedVersion.getVersionStatus(),
                savedDoc.getIndexStatus(),
                savedDoc.isAiIndexable(),
                savedDoc.getLockVersion(),
                piiScan.flags(),
                shouldIndex,
                request.contentMarkdown()
        );
    }

    private String serializeJson(Object value, String fallback) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return fallback;
        }
    }

    private String trimOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private String computeSha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Không khởi tạo được thuật toán SHA-256", ex);
        }
    }
}
