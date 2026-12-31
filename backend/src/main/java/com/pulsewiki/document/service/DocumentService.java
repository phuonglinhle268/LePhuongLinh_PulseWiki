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
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.OrgSettingsService;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.dto.response.PagedResponse;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.request.AclEntryRequest;
import com.pulsewiki.document.dto.request.CreateDocumentRequest;
import com.pulsewiki.document.dto.request.UpdateDocumentAclRequest;
import com.pulsewiki.document.dto.request.UpdateDocumentRequest;
import com.pulsewiki.document.dto.response.DocumentAclResponse;
import com.pulsewiki.document.dto.response.DocumentDetailResponse;
import com.pulsewiki.document.dto.response.DocumentSummaryResponse;
import com.pulsewiki.document.dto.response.ShareCandidateResponse;
import com.pulsewiki.document.model.entity.DocumentAclEntity;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.entity.DocumentVersionEntity;
import com.pulsewiki.document.model.enums.AclGranteeType;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.IndexStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.document.model.enums.VersionStatus;
import com.pulsewiki.document.repository.DocumentAclRepository;
import com.pulsewiki.document.repository.DocumentRepository;
import com.pulsewiki.document.repository.DocumentVersionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Dịch vụ nghiệp vụ CRUD tài liệu Wiki (KAN-24 / UC-05):
 * - Cô lập đa tổ chức & kiểm tra 3 mức bảo mật + ACL (`DocumentAccessService`).
 * - Kiểm soát hạn mức tài liệu gói hiện tại (`OrgQuotaService`).
 * - Quét PII cục bộ trước khi lưu (`PiiScannerService`).
 * - Chống ghi đè đồng thời bằng Optimistic Locking `lock_version` -> `409 DOC_LOCK_CONFLICT`.
 */
@Service
public class DocumentService {

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<PiiFlagResponse>> PII_FLAG_LIST_TYPE = new TypeReference<>() {};

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentAclRepository aclRepository;
    private final DocumentAccessService accessService;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final OrgSettingsService orgSettingsService;
    private final OrgQuotaService orgQuotaService;
    private final PiiScannerService piiScannerService;
    private final AuditEventService auditEventService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DocumentService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            DocumentAclRepository aclRepository,
            DocumentAccessService accessService,
            DepartmentRepository departmentRepository,
            UserRepository userRepository,
            OrgSettingsService orgSettingsService,
            OrgQuotaService orgQuotaService,
            PiiScannerService piiScannerService,
            AuditEventService auditEventService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.aclRepository = aclRepository;
        this.accessService = accessService;
        this.departmentRepository = departmentRepository;
        this.userRepository = userRepository;
        this.orgSettingsService = orgSettingsService;
        this.orgQuotaService = orgQuotaService;
        this.piiScannerService = piiScannerService;
        this.auditEventService = auditEventService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * Liệt kê danh sách tài liệu Wiki mà người dùng có quyền đọc trong tổ chức, hỗ trợ lọc và phân trang.
     */
    @Transactional(readOnly = true)
    public PagedResponse<DocumentSummaryResponse> listDocuments(
            UserPrincipal principal,
            UUID departmentId,
            DocumentStatus status,
            DocType docType,
            SecurityLevel securityLevel,
            String query,
            int page,
            int size
    ) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        String normalizedQuery = query == null ? null : query.trim().toLowerCase(Locale.ROOT);

        List<DocumentEntity> orgDocs = documentRepository.findByOrgIdAndDeletedAtIsNullOrderByUpdatedAtDesc(orgId);
        List<DocumentEntity> visibleDocs = new ArrayList<>();

        for (DocumentEntity doc : orgDocs) {
            if (departmentId != null && !departmentId.equals(doc.getDepartmentId())) {
                continue;
            }
            if (status != null && status != doc.getStatus()) {
                continue;
            }
            if (docType != null && docType != doc.getDocType()) {
                continue;
            }
            if (securityLevel != null && securityLevel != doc.getSecurityLevel()) {
                continue;
            }
            if (normalizedQuery != null && !normalizedQuery.isEmpty()
                    && !doc.getTitle().toLowerCase(Locale.ROOT).contains(normalizedQuery)) {
                continue;
            }
            List<DocumentAclEntity> acls = aclRepository.findByDocumentIdOrderByCreatedAtAsc(doc.getId());
            if (accessService.canRead(principal, doc, acls)) {
                visibleDocs.add(doc);
            }
        }

        int totalElements = visibleDocs.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);
        int fromIdx = Math.min(safePage * safeSize, totalElements);
        int toIdx = Math.min(fromIdx + safeSize, totalElements);

        List<DocumentSummaryResponse> items = visibleDocs.subList(fromIdx, toIdx).stream()
                .map(this::toSummaryResponse)
                .toList();

        return new PagedResponse<>(items, safePage, safeSize, totalElements, totalPages);
    }

    /**
     * Xem chi tiết tài liệu Wiki kèm nội dung phiên bản hiện hành, cờ PII an toàn và danh sách ACL.
     */
    @Transactional(readOnly = true)
    public DocumentDetailResponse getDocument(UserPrincipal principal, UUID documentId) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        List<DocumentAclEntity> aclEntries = accessService.assertCanRead(principal, doc);
        DocumentVersionEntity version = loadCurrentVersion(doc);
        return toDetailResponse(doc, version, aclEntries);
    }

    /**
     * Tạo mới tài liệu Wiki (Editor lưu nháp; Doc Owner / Company Admin có thể xuất bản ngay).
     */
    @Transactional
    public DocumentDetailResponse createDocument(UserPrincipal principal, CreateDocumentRequest request) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        if (principal.role() == Role.VIEWER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Người xem không có quyền tạo tài liệu mới."
            );
        }

        boolean publish = Boolean.TRUE.equals(request.publish());
        if (publish && principal.role() == Role.EDITOR) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Biên tập viên không thể tự xuất bản tài liệu chính thức; vui lòng lưu nháp hoặc gửi duyệt."
            );
        }

        // Kiểm tra giới hạn số tài liệu của gói cước hiện tại
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long currentDocCount = documentRepository.countByOrgIdAndStatusNot(orgId, DocumentStatus.DELETED);
        if (currentDocCount >= limits.maxDocuments()) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "QUOTA_EXCEEDED",
                    "Công ty đã đạt giới hạn tối đa số lượng tài liệu của gói " + limits.planCode() + ".",
                    Map.of(
                            "quotaType", "DOCUMENTS",
                            "limit", limits.maxDocuments(),
                            "used", currentDocCount
                    )
            );
        }

        // Xác thực phòng ban thuộc đúng orgId và người tạo được phép ghi vào phòng ban đó
        departmentRepository.findByIdAndOrgIdAndDeletedAtIsNull(request.departmentId(), orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy phòng ban cố định trong công ty."
                ));
        if (principal.role() != Role.COMPANY_ADMIN && !principal.departmentIds().contains(request.departmentId())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Bạn chỉ được tạo tài liệu trong phòng ban mình phụ trách."
            );
        }

        validateDates(request.effectiveDate(), request.expiryDate());

        // Chạy quét PII cục bộ Pre-LLM theo chính sách công ty (UC-20)
        OrgSettingsResponse orgSettings = orgSettingsService.getSettings(principal);
        String combinedText = request.title().trim() + "\n" + request.contentMarkdown();
        PiiScanResult piiScan = piiScannerService.scanAndEnforce(combinedText, orgSettings.piiPolicy());

        SecurityLevel effectiveSecurity = piiScan.forceRestricted()
                ? SecurityLevel.RESTRICTED
                : request.securityLevel();
        boolean effectiveAiIndexable = !piiScan.forceRestricted()
                && (request.aiIndexable() == null || request.aiIndexable());

        Instant now = clock.instant();
        int reviewCycleDays = request.reviewCycleDays() != null
                ? request.reviewCycleDays()
                : orgSettings.reviewCycleDays();

        DocumentEntity doc = new DocumentEntity();
        doc.setOrgId(orgId);
        doc.setDepartmentId(request.departmentId());
        doc.setOwnerId(principal.userId());
        doc.setTitle(request.title().trim());
        doc.setDocType(request.docType());
        doc.setSecurityLevel(effectiveSecurity);
        doc.setAiIndexable(effectiveAiIndexable);
        doc.setEffectiveDate(request.effectiveDate());
        doc.setExpiryDate(request.expiryDate());
        doc.setReviewCycleDays(reviewCycleDays);
        doc.setTagsJsonb(writeJson(normalizeTags(request.tags()), "[]"));
        doc.setUpdatedAt(now);

        if (publish) {
            doc.setStatus(DocumentStatus.VERIFIED);
            doc.setVerifiedAt(now);
            doc.setNextReviewAt(now.plus(reviewCycleDays, ChronoUnit.DAYS));
            doc.setIndexStatus(effectiveAiIndexable ? IndexStatus.PENDING : IndexStatus.SKIPPED);
        } else {
            doc.setStatus(DocumentStatus.DRAFT);
            doc.setIndexStatus(IndexStatus.SKIPPED);
        }

        doc = documentRepository.saveAndFlush(doc);

        DocumentVersionEntity version = new DocumentVersionEntity();
        version.setDocumentId(doc.getId());
        version.setVersionNumber(1);
        version.setVersionLabel("v1.0");
        version.setVersionStatus(publish ? VersionStatus.CURRENT : VersionStatus.DRAFT);
        version.setContentMarkdown(request.contentMarkdown());
        version.setContentHash(computeSha256Hex(request.contentMarkdown()));
        version.setPiiFlagsJsonb(writeJson(piiScan.flags(), "[]"));
        version.setChangeNote(trimToNull(request.changeNote()));
        version.setCreatedBy(principal.userId());
        version = versionRepository.save(version);

        // Gắn current_version_id bằng câu UPDATE trực tiếp để giữ nguyên lock_version = 0 cho bản mới tạo
        documentRepository.linkInitialVersion(doc.getId(), version.getId());
        doc.setCurrentVersionId(version.getId());

        List<DocumentAclEntity> savedAcls = replaceAclEntries(orgId, doc.getId(), request.aclEntries());

        auditEventService.record(
                orgId,
                principal.userId(),
                "CREATE_DOCUMENT",
                "DOCUMENT",
                doc.getId(),
                Map.of(
                        "docType", doc.getDocType().name(),
                        "status", doc.getStatus().name(),
                        "securityLevel", doc.getSecurityLevel().name(),
                        "aiIndexable", doc.isAiIndexable(),
                        "piiDetected", piiScan.piiDetected()
                )
        );

        return toDetailResponse(doc, version, savedAcls);
    }

    /**
     * Cập nhật tài liệu Wiki có kiểm tra {@code lockVersion} chống ghi đè đồng thời (409 DOC_LOCK_CONFLICT).
     */
    @Transactional
    public DocumentDetailResponse updateDocument(
            UserPrincipal principal,
            UUID documentId,
            UpdateDocumentRequest request
    ) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        List<DocumentAclEntity> aclEntries = accessService.assertCanEdit(principal, doc);

        if (!Objects.equals(doc.getLockVersion(), request.lockVersion())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DOC_LOCK_CONFLICT",
                    "Tài liệu đã được người khác cập nhật. Vui lòng tải lại phiên bản mới nhất.",
                    Map.of("currentLockVersion", doc.getLockVersion())
            );
        }

        validateDates(request.effectiveDate(), request.expiryDate());

        OrgSettingsResponse orgSettings = orgSettingsService.getSettings(principal);
        String combinedText = request.title().trim() + "\n" + request.contentMarkdown();
        PiiScanResult piiScan = piiScannerService.scanAndEnforce(combinedText, orgSettings.piiPolicy());

        SecurityLevel effectiveSecurity = piiScan.forceRestricted()
                ? SecurityLevel.RESTRICTED
                : request.securityLevel();
        boolean effectiveAiIndexable = !piiScan.forceRestricted()
                && (request.aiIndexable() == null ? doc.isAiIndexable() : request.aiIndexable());

        Instant now = clock.instant();
        int reviewCycleDays = request.reviewCycleDays() != null
                ? request.reviewCycleDays()
                : doc.getReviewCycleDays();

        doc.setTitle(request.title().trim());
        doc.setDocType(request.docType());
        doc.setSecurityLevel(effectiveSecurity);
        doc.setAiIndexable(effectiveAiIndexable);
        doc.setEffectiveDate(request.effectiveDate());
        doc.setExpiryDate(request.expiryDate());
        doc.setReviewCycleDays(reviewCycleDays);
        if (request.tags() != null) {
            doc.setTagsJsonb(writeJson(normalizeTags(request.tags()), "[]"));
        }
        doc.setUpdatedAt(now);

        if (!effectiveAiIndexable) {
            doc.setIndexStatus(IndexStatus.SKIPPED);
        } else if (doc.getStatus() == DocumentStatus.VERIFIED) {
            doc.setIndexStatus(IndexStatus.PENDING);
        }

        DocumentVersionEntity currentVersion = loadCurrentVersion(doc);
        currentVersion.setContentMarkdown(request.contentMarkdown());
        currentVersion.setContentHash(computeSha256Hex(request.contentMarkdown()));
        currentVersion.setPiiFlagsJsonb(writeJson(piiScan.flags(), "[]"));
        if (request.changeNote() != null) {
            currentVersion.setChangeNote(trimToNull(request.changeNote()));
        }
        versionRepository.save(currentVersion);

        // Nếu chỉ sửa version hoặc metadata không thay đổi trường trên DocumentEntity, đảm bảo vẫn tăng lock_version
        try {
            doc.setUpdatedAt(now);
            doc = documentRepository.saveAndFlush(doc);
        } catch (ObjectOptimisticLockingFailureException ex) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DOC_LOCK_CONFLICT",
                    "Tài liệu vừa được người khác cập nhật đồng thời. Vui lòng tải lại.",
                    Map.of("currentLockVersion", doc.getLockVersion())
            );
        }

        auditEventService.record(
                orgId,
                principal.userId(),
                "UPDATE_DOCUMENT",
                "DOCUMENT",
                doc.getId(),
                Map.of(
                        "lockVersion", doc.getLockVersion(),
                        "securityLevel", doc.getSecurityLevel().name(),
                        "aiIndexable", doc.isAiIndexable(),
                        "piiDetected", piiScan.piiDetected()
                )
        );

        return toDetailResponse(doc, currentVersion, aclEntries);
    }

    /**
     * Lấy danh sách thành viên đang hoạt động trong cùng tổ chức để gán quyền chia sẻ {@code document_acl} (KAN-165).
     */
    @Transactional(readOnly = true)
    public List<ShareCandidateResponse> listShareCandidates(UserPrincipal principal) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        return userRepository.findByOrgIdOrderByCreatedAtDesc(orgId).stream()
                .filter(u -> u.getStatus() == UserStatus.ACTIVE && u.getRole() != Role.SYSTEM_ADMIN)
                .map(u -> new ShareCandidateResponse(u.getId(), u.getFullName(), u.getEmail(), u.getRole()))
                .toList();
    }

    /**
     * Cập nhật danh sách chia sẻ tường minh {@code document_acl} cho tài liệu (Company Admin / Doc Owner / Owner).
     */
    @Transactional
    public List<DocumentAclResponse> updateAcl(
            UserPrincipal principal,
            UUID documentId,
            UpdateDocumentAclRequest request
    ) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanManageGovernance(principal, doc);

        List<DocumentAclEntity> saved = replaceAclEntries(orgId, doc.getId(), request.entries());

        auditEventService.record(
                orgId,
                principal.userId(),
                "UPDATE_DOCUMENT_ACL",
                "DOCUMENT",
                doc.getId(),
                Map.of("aclCount", saved.size())
        );

        return saved.stream().map(this::toAclResponse).toList();
    }

    private List<DocumentAclEntity> replaceAclEntries(
            UUID orgId,
            UUID documentId,
            List<AclEntryRequest> entries
    ) {
        aclRepository.deleteByDocumentId(documentId);
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }

        // Loại bỏ trùng lặp theo cặp (granteeType, granteeId) và xác minh thuộc đúng orgId (chống IDOR)
        Map<String, AclEntryRequest> uniqueEntries = new LinkedHashMap<>();
        for (AclEntryRequest entry : entries) {
            validateAclGranteeBelongsToOrg(orgId, entry);
            uniqueEntries.put(entry.granteeType().name() + ":" + entry.granteeId(), entry);
        }

        List<DocumentAclEntity> toSave = new ArrayList<>();
        for (AclEntryRequest entry : uniqueEntries.values()) {
            DocumentAclEntity entity = new DocumentAclEntity();
            entity.setDocumentId(documentId);
            entity.setGranteeType(entry.granteeType());
            entity.setGranteeId(entry.granteeId());
            entity.setPermission(entry.permission());
            toSave.add(entity);
        }
        return aclRepository.saveAll(toSave);
    }

    private void validateAclGranteeBelongsToOrg(UUID orgId, AclEntryRequest entry) {
        if (entry.granteeType() == AclGranteeType.USER) {
            userRepository.findByIdAndOrgId(entry.granteeId(), orgId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.BAD_REQUEST,
                            "BAD_REQUEST",
                            "Người dùng được chia sẻ không thuộc tổ chức này."
                    ));
        } else if (entry.granteeType() == AclGranteeType.DEPARTMENT) {
            departmentRepository.findByIdAndOrgIdAndDeletedAtIsNull(entry.granteeId(), orgId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.BAD_REQUEST,
                            "BAD_REQUEST",
                            "Phòng ban được chia sẻ không thuộc tổ chức này."
                    ));
        }
    }

    private DocumentVersionEntity loadCurrentVersion(DocumentEntity doc) {
        if (doc.getCurrentVersionId() != null) {
            return versionRepository.findById(doc.getCurrentVersionId())
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND,
                            "RESOURCE_NOT_FOUND",
                            "Không tìm thấy phiên bản hiện hành của tài liệu."
                    ));
        }
        return versionRepository.findTopByDocumentIdOrderByVersionNumberDesc(doc.getId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Tài liệu chưa có phiên bản nội dung."
                ));
    }

    private void validateDates(java.time.LocalDate effectiveDate, java.time.LocalDate expiryDate) {
        if (effectiveDate != null && expiryDate != null && expiryDate.isBefore(effectiveDate)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Ngày hết hạn phải lớn hơn hoặc bằng ngày hiệu lực."
            );
        }
    }

    private DocumentSummaryResponse toSummaryResponse(DocumentEntity doc) {
        String versionLabel = doc.getCurrentVersionId() == null
                ? "v1.0"
                : versionRepository.findById(doc.getCurrentVersionId())
                        .map(DocumentVersionEntity::getVersionLabel)
                        .orElse("v1.0");
        return new DocumentSummaryResponse(
                doc.getId(),
                doc.getOrgId(),
                doc.getDepartmentId(),
                doc.getOwnerId(),
                doc.getCurrentVersionId(),
                versionLabel,
                doc.getTitle(),
                doc.getDocType(),
                doc.getStatus(),
                doc.getSecurityLevel(),
                doc.isAiIndexable(),
                doc.getIndexStatus(),
                doc.getEffectiveDate(),
                doc.getExpiryDate(),
                doc.getLockVersion() == null ? 0 : doc.getLockVersion(),
                readJson(doc.getTagsJsonb(), STRING_LIST_TYPE, List.of()),
                doc.getUpdatedAt()
        );
    }

    private DocumentDetailResponse toDetailResponse(
            DocumentEntity doc,
            DocumentVersionEntity version,
            List<DocumentAclEntity> aclEntries
    ) {
        return new DocumentDetailResponse(
                doc.getId(),
                doc.getOrgId(),
                doc.getDepartmentId(),
                doc.getOwnerId(),
                doc.getCurrentVersionId(),
                version.getVersionNumber(),
                version.getVersionLabel(),
                version.getVersionStatus(),
                doc.getTitle(),
                version.getContentMarkdown(),
                version.getContentHash(),
                version.getFileStorageKey(),
                doc.getDocType(),
                doc.getStatus(),
                doc.getSecurityLevel(),
                doc.isAiIndexable(),
                doc.getIndexStatus(),
                doc.getEffectiveDate(),
                doc.getExpiryDate(),
                doc.getReviewCycleDays(),
                doc.getVerifiedAt(),
                doc.getNextReviewAt(),
                doc.getLockVersion() == null ? 0 : doc.getLockVersion(),
                readJson(doc.getTagsJsonb(), STRING_LIST_TYPE, List.of()),
                readJson(version.getPiiFlagsJsonb(), PII_FLAG_LIST_TYPE, List.of()),
                aclEntries.stream().map(this::toAclResponse).toList(),
                doc.getUpdatedAt()
        );
    }

    private DocumentAclResponse toAclResponse(DocumentAclEntity acl) {
        return new DocumentAclResponse(
                acl.getId(),
                acl.getDocumentId(),
                acl.getGranteeType(),
                acl.getGranteeId(),
                acl.getPermission(),
                acl.getCreatedAt()
        );
    }

    private List<String> normalizeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return Collections.emptyList();
        }
        return tags.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    private String writeJson(Object value, String fallback) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return fallback;
        }
    }

    private <T> T readJson(String raw, TypeReference<T> typeRef, T fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(raw, typeRef);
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
