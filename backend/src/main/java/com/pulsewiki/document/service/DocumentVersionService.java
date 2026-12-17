package com.pulsewiki.document.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.dto.response.PiiFlagResponse;
import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.dto.response.OrgSettingsResponse;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.OrgSettingsService;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.request.PublishNewVersionRequest;
import com.pulsewiki.document.dto.request.RollbackVersionRequest;
import com.pulsewiki.document.dto.request.VerifyDocumentRequest;
import com.pulsewiki.document.dto.response.DocumentDetailResponse;
import com.pulsewiki.document.dto.response.DocumentVersionResponse;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.entity.DocumentVersionEntity;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.IndexStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.document.model.enums.VersionStatus;
import com.pulsewiki.document.repository.DocumentChunkCleanupRepository;
import com.pulsewiki.document.repository.DocumentRepository;
import com.pulsewiki.document.repository.DocumentVersionRepository;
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
 * Dịch vụ quản lý vòng đời phiên bản tài liệu Wiki (KAN-25 / BR-M2-01 / UC-07 / UC-08):
 * - Nâng cấp phiên bản mới (`CURRENT`) và chuyển bản cũ sang `SUPERSEDED` mà không bao giờ xóa bản cũ.
 * - Phê duyệt / xuất bản (`verify`), khôi phục (`rollback`) tạo bản mới từ bản lịch sử.
 * - Lưu trữ (`archive`), khôi phục (`restore`) và xóa mềm (`softDelete`) kèm dọn sạch `document_chunks`.
 */
@Service
public class DocumentVersionService {

    private static final TypeReference<List<PiiFlagResponse>> PII_FLAG_LIST_TYPE = new TypeReference<>() {};

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentChunkCleanupRepository chunkCleanupRepository;
    private final DocumentAccessService accessService;
    private final DocumentService documentService;
    private final OrgSettingsService orgSettingsService;
    private final PiiScannerService piiScannerService;
    private final AuditEventService auditEventService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DocumentVersionService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            DocumentChunkCleanupRepository chunkCleanupRepository,
            DocumentAccessService accessService,
            DocumentService documentService,
            OrgSettingsService orgSettingsService,
            PiiScannerService piiScannerService,
            AuditEventService auditEventService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.chunkCleanupRepository = chunkCleanupRepository;
        this.accessService = accessService;
        this.documentService = documentService;
        this.orgSettingsService = orgSettingsService;
        this.piiScannerService = piiScannerService;
        this.auditEventService = auditEventService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * Liệt kê toàn bộ lịch sử phiên bản của tài liệu (mới nhất trước).
     */
    @Transactional(readOnly = true)
    public List<DocumentVersionResponse> listVersions(UserPrincipal principal, UUID documentId) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanRead(principal, doc);

        return versionRepository.findByDocumentIdOrderByVersionNumberDesc(doc.getId()).stream()
                .map(this::toVersionResponse)
                .toList();
    }

    /**
     * Tạo phiên bản mới {@code v(N+1).0} cho tài liệu; nếu xuất bản thì tự chuyển bản CURRENT trước đó sang SUPERSEDED.
     */
    @Transactional
    public DocumentVersionResponse createNewVersion(
            UserPrincipal principal,
            UUID documentId,
            PublishNewVersionRequest request
    ) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanEdit(principal, doc);

        boolean publish = Boolean.TRUE.equals(request.publish());
        if (publish && principal.role() == Role.EDITOR) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Biên tập viên không thể tự xuất bản phiên bản chính thức."
            );
        }

        if (!Objects.equals(doc.getLockVersion(), request.lockVersion())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DOC_LOCK_CONFLICT",
                    "Tài liệu đã được cập nhật bởi người khác. Vui lòng tải lại.",
                    Map.of("currentLockVersion", doc.getLockVersion())
            );
        }

        OrgSettingsResponse orgSettings = orgSettingsService.getSettings(principal);
        PiiScanResult piiScan = piiScannerService.scanAndEnforce(
                doc.getTitle() + "\n" + request.contentMarkdown(),
                orgSettings.piiPolicy()
        );

        if (piiScan.forceRestricted()) {
            doc.setSecurityLevel(SecurityLevel.RESTRICTED);
            doc.setAiIndexable(false);
        }

        int nextVersionNumber = versionRepository.findTopByDocumentIdOrderByVersionNumberDesc(doc.getId())
                .map(v -> v.getVersionNumber() + 1)
                .orElse(1);

        if (publish) {
            // Bảo toàn lịch sử: chuyển mọi bản CURRENT trước đó sang SUPERSEDED (tuyệt đối không xóa)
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
        newVersion.setContentHash(computeSha256Hex(request.contentMarkdown()));
        newVersion.setFileStorageKey(request.fileStorageKey());
        newVersion.setPiiFlagsJsonb(writeJson(piiScan.flags(), "[]"));
        newVersion.setChangeNote(trimToNull(request.changeNote()));
        newVersion.setCreatedBy(principal.userId());
        newVersion = versionRepository.save(newVersion);

        Instant now = clock.instant();
        doc.setUpdatedAt(now);
        if (publish) {
            doc.setCurrentVersionId(newVersion.getId());
            doc.setStatus(DocumentStatus.VERIFIED);
            doc.setVerifiedAt(now);
            doc.setNextReviewAt(now.plus(doc.getReviewCycleDays(), ChronoUnit.DAYS));
            doc.setIndexStatus(doc.isAiIndexable() ? IndexStatus.PENDING : IndexStatus.SKIPPED);
        } else if (doc.getCurrentVersionId() == null) {
            doc.setCurrentVersionId(newVersion.getId());
        }
        documentRepository.saveAndFlush(doc);

        auditEventService.record(
                orgId,
                principal.userId(),
                publish ? "PUBLISH_VERSION" : "CREATE_DRAFT_VERSION",
                "DOCUMENT",
                doc.getId(),
                Map.of(
                        "versionNumber", newVersion.getVersionNumber(),
                        "versionLabel", newVersion.getVersionLabel(),
                        "versionStatus", newVersion.getVersionStatus().name()
                )
        );

        return toVersionResponse(newVersion);
    }

    /**
     * Phê duyệt / xác nhận một phiên bản trở thành bản chính thức {@code CURRENT}.
     */
    @Transactional
    public DocumentDetailResponse verifyDocument(
            UserPrincipal principal,
            UUID documentId,
            VerifyDocumentRequest request
    ) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanManageGovernance(principal, doc);

        if (request != null && request.lockVersion() != null
                && !Objects.equals(doc.getLockVersion(), request.lockVersion())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DOC_LOCK_CONFLICT",
                    "Tài liệu đã thay đổi. Vui lòng tải lại trước khi xác nhận.",
                    Map.of("currentLockVersion", doc.getLockVersion())
            );
        }

        UUID targetVerId = (request != null && request.versionId() != null)
                ? request.versionId()
                : doc.getCurrentVersionId();

        DocumentVersionEntity targetVersion = targetVerId != null
                ? versionRepository.findByIdAndDocumentId(targetVerId, doc.getId())
                        .orElseThrow(() -> new ApiException(
                                HttpStatus.NOT_FOUND,
                                "RESOURCE_NOT_FOUND",
                                "Không tìm thấy phiên bản cần xác nhận."
                        ))
                : versionRepository.findTopByDocumentIdOrderByVersionNumberDesc(doc.getId())
                        .orElseThrow(() -> new ApiException(
                                HttpStatus.NOT_FOUND,
                                "RESOURCE_NOT_FOUND",
                                "Tài liệu chưa có phiên bản để xác nhận."
                        ));

        versionRepository.markCurrentVersionsSuperseded(
                doc.getId(),
                VersionStatus.CURRENT,
                VersionStatus.SUPERSEDED
        );
        targetVersion.setVersionStatus(VersionStatus.CURRENT);
        versionRepository.save(targetVersion);

        Instant now = clock.instant();
        doc.setCurrentVersionId(targetVersion.getId());
        doc.setStatus(DocumentStatus.VERIFIED);
        doc.setVerifiedAt(now);
        doc.setNextReviewAt(now.plus(doc.getReviewCycleDays(), ChronoUnit.DAYS));
        doc.setIndexStatus(doc.isAiIndexable() ? IndexStatus.PENDING : IndexStatus.SKIPPED);
        doc.setUpdatedAt(now);
        documentRepository.saveAndFlush(doc);

        auditEventService.record(
                orgId,
                principal.userId(),
                "VERIFY_DOCUMENT",
                "DOCUMENT",
                doc.getId(),
                Map.of("versionLabel", targetVersion.getVersionLabel())
        );

        return documentService.getDocument(principal, doc.getId());
    }

    /**
     * Khôi phục (Rollback) về nội dung của một phiên bản cũ: giữ nguyên toàn bộ lịch sử cũ và tạo phiên bản mới CURRENT.
     */
    @Transactional
    public DocumentDetailResponse rollbackToVersion(
            UserPrincipal principal,
            UUID documentId,
            RollbackVersionRequest request
    ) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanManageGovernance(principal, doc);

        DocumentVersionEntity historical = versionRepository
                .findByIdAndDocumentId(request.targetVersionId(), doc.getId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy phiên bản lịch sử cần khôi phục."
                ));

        int nextVersionNumber = versionRepository.findTopByDocumentIdOrderByVersionNumberDesc(doc.getId())
                .map(v -> v.getVersionNumber() + 1)
                .orElse(1);

        versionRepository.markCurrentVersionsSuperseded(
                doc.getId(),
                VersionStatus.CURRENT,
                VersionStatus.SUPERSEDED
        );

        DocumentVersionEntity restoredVersion = new DocumentVersionEntity();
        restoredVersion.setDocumentId(doc.getId());
        restoredVersion.setVersionNumber(nextVersionNumber);
        restoredVersion.setVersionLabel("v" + nextVersionNumber + ".0");
        restoredVersion.setVersionStatus(VersionStatus.CURRENT);
        restoredVersion.setContentMarkdown(historical.getContentMarkdown());
        restoredVersion.setContentHash(historical.getContentHash());
        restoredVersion.setFileStorageKey(historical.getFileStorageKey());
        restoredVersion.setPiiFlagsJsonb(historical.getPiiFlagsJsonb());
        restoredVersion.setChangeNote(
                trimToNull(request.changeNote()) != null
                        ? trimToNull(request.changeNote())
                        : "Khôi phục từ phiên bản " + historical.getVersionLabel()
        );
        restoredVersion.setCreatedBy(principal.userId());
        restoredVersion = versionRepository.save(restoredVersion);

        Instant now = clock.instant();
        doc.setCurrentVersionId(restoredVersion.getId());
        doc.setStatus(DocumentStatus.VERIFIED);
        doc.setVerifiedAt(now);
        doc.setNextReviewAt(now.plus(doc.getReviewCycleDays(), ChronoUnit.DAYS));
        doc.setIndexStatus(doc.isAiIndexable() ? IndexStatus.PENDING : IndexStatus.SKIPPED);
        doc.setUpdatedAt(now);
        documentRepository.saveAndFlush(doc);

        auditEventService.record(
                orgId,
                principal.userId(),
                "ROLLBACK_DOCUMENT",
                "DOCUMENT",
                doc.getId(),
                Map.of(
                        "fromVersion", historical.getVersionLabel(),
                        "newVersion", restoredVersion.getVersionLabel()
                )
        );

        return documentService.getDocument(principal, doc.getId());
    }

    /**
     * Lưu trữ tài liệu (Archive): chuyển trạng thái ARCHIVED và xóa chunks khỏi chỉ mục RAG.
     */
    @Transactional
    public DocumentDetailResponse archiveDocument(UserPrincipal principal, UUID documentId) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanManageGovernance(principal, doc);

        doc.setStatus(DocumentStatus.ARCHIVED);
        doc.setIndexStatus(IndexStatus.SKIPPED);
        doc.setUpdatedAt(clock.instant());
        documentRepository.saveAndFlush(doc);

        int removedChunks = chunkCleanupRepository.deleteByDocumentId(doc.getId());

        auditEventService.record(
                orgId,
                principal.userId(),
                "ARCHIVE_DOCUMENT",
                "DOCUMENT",
                doc.getId(),
                Map.of("removedChunks", removedChunks)
        );

        return documentService.getDocument(principal, doc.getId());
    }

    /**
     * Khôi phục tài liệu đang ở trạng thái ARCHIVED về VERIFIED (hoặc DRAFT nếu chưa từng xuất bản).
     */
    @Transactional
    public DocumentDetailResponse restoreDocument(UserPrincipal principal, UUID documentId) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanManageGovernance(principal, doc);

        if (doc.getStatus() != DocumentStatus.ARCHIVED) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Chỉ có thể khôi phục tài liệu đang ở trạng thái Lưu trữ (ARCHIVED)."
            );
        }

        boolean hasCurrentVersion = doc.getVerifiedAt() != null;
        doc.setStatus(hasCurrentVersion ? DocumentStatus.VERIFIED : DocumentStatus.DRAFT);
        doc.setIndexStatus(hasCurrentVersion && doc.isAiIndexable() ? IndexStatus.PENDING : IndexStatus.SKIPPED);
        doc.setUpdatedAt(clock.instant());
        documentRepository.saveAndFlush(doc);

        auditEventService.record(
                orgId,
                principal.userId(),
                "RESTORE_DOCUMENT",
                "DOCUMENT",
                doc.getId(),
                Map.of("status", doc.getStatus().name())
        );

        return documentService.getDocument(principal, doc.getId());
    }

    /**
     * Xóa mềm tài liệu (Soft Delete): gắn {@code deleted_at}, chuyển {@code DELETED} và xóa sạch {@code document_chunks}.
     */
    @Transactional
    public void softDeleteDocument(UserPrincipal principal, UUID documentId) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanManageGovernance(principal, doc);

        Instant now = clock.instant();
        doc.setStatus(DocumentStatus.DELETED);
        doc.setDeletedAt(now);
        doc.setIndexStatus(IndexStatus.SKIPPED);
        doc.setUpdatedAt(now);
        documentRepository.saveAndFlush(doc);

        // Bắt buộc xóa sạch các chunks trong chỉ mục tìm kiếm để không rò rỉ trong RAG (UC-08)
        int removedChunks = chunkCleanupRepository.deleteByDocumentId(doc.getId());

        auditEventService.record(
                orgId,
                principal.userId(),
                "DELETE_DOCUMENT",
                "DOCUMENT",
                doc.getId(),
                Map.of("removedChunks", removedChunks)
        );
    }

    private DocumentVersionResponse toVersionResponse(DocumentVersionEntity v) {
        List<PiiFlagResponse> flags;
        try {
            flags = (v.getPiiFlagsJsonb() == null || v.getPiiFlagsJsonb().isBlank())
                    ? List.of()
                    : objectMapper.readValue(v.getPiiFlagsJsonb(), PII_FLAG_LIST_TYPE);
        } catch (JsonProcessingException ex) {
            flags = List.of();
        }
        return new DocumentVersionResponse(
                v.getId(),
                v.getDocumentId(),
                v.getVersionNumber(),
                v.getVersionLabel(),
                v.getVersionStatus(),
                v.getContentMarkdown(),
                v.getContentHash(),
                v.getFileStorageKey(),
                v.getChangeNote(),
                flags,
                v.getCreatedBy(),
                v.getCreatedAt()
        );
    }

    private String writeJson(Object value, String fallback) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return fallback;
        }
    }

    private String computeSha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Không khởi tạo được thuật toán SHA-256", ex);
        }
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
