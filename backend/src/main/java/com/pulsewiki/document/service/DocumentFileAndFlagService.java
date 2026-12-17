package com.pulsewiki.document.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.request.FlagDocumentRequest;
import com.pulsewiki.document.dto.response.DownloadedFilePayload;
import com.pulsewiki.document.dto.response.FlagDocumentResponse;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.entity.DocumentVersionEntity;
import com.pulsewiki.document.model.enums.AllowedFileType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.FlagType;
import com.pulsewiki.document.repository.DocumentRepository;
import com.pulsewiki.document.repository.DocumentVersionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ tải xuống tệp đính kèm gốc (có kiểm tra quyền & hỗ trợ phiên bản cũ SUPERSEDED)
 * và gắn cờ báo lỗi tài liệu chuyển trạng thái NEEDS_REVIEW + thông báo cho Doc Owner (KAN-26).
 */
@Service
public class DocumentFileAndFlagService {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentAccessService accessService;
    private final FileStorageService fileStorageService;
    private final AuditEventService auditEventService;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DocumentFileAndFlagService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            DocumentAccessService accessService,
            FileStorageService fileStorageService,
            AuditEventService auditEventService,
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.accessService = accessService;
        this.fileStorageService = fileStorageService;
        this.auditEventService = auditEventService;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * Tải xuống tệp gốc của phiên bản hiện hành hoặc một phiên bản lịch sử (kể cả SUPERSEDED).
     * Kiểm tra chặt quyền đọc theo {@code org_id}, 3 mức bảo mật và {@code document_acl}.
     */
    @Transactional
    public DownloadedFilePayload downloadOriginalFile(
            UserPrincipal principal,
            UUID documentId,
            UUID versionId
    ) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanRead(principal, doc);

        DocumentVersionEntity version = resolveTargetVersion(doc, versionId);
        String storageKey = version.getFileStorageKey();
        if (storageKey == null || storageKey.isBlank()) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "RESOURCE_NOT_FOUND",
                    "Phiên bản tài liệu này không có tệp đính kèm gốc."
            );
        }

        byte[] bytes = fileStorageService.readBytes(storageKey);
        String extension = extractExtension(storageKey);
        String mimeType = resolveMimeType(extension);
        String downloadFilename = buildSafeDownloadFilename(doc.getTitle(), version.getVersionLabel(), extension);

        auditEventService.record(
                orgId,
                principal.userId(),
                "DOWNLOAD_FILE",
                "DOCUMENT",
                doc.getId(),
                Map.of("versionLabel", version.getVersionLabel())
        );

        return new DownloadedFilePayload(bytes, downloadFilename, mimeType);
    }

    /**
     * Gắn cờ báo lỗi / thông tin lỗi thời trên tài liệu:
     * chuyển trạng thái sang {@code NEEDS_REVIEW}, lưu metadata và tạo thông báo cho {@code owner_id}.
     */
    @Transactional
    public FlagDocumentResponse flagDocument(
            UserPrincipal principal,
            UUID documentId,
            FlagDocumentRequest request
    ) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        DocumentEntity doc = accessService.loadActiveDocumentInOrg(documentId, orgId);
        accessService.assertCanRead(principal, doc);

        if (doc.getStatus() == DocumentStatus.ARCHIVED || doc.getStatus() == DocumentStatus.DELETED) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Không thể gắn cờ báo lỗi cho tài liệu đã lưu trữ hoặc đã xóa."
            );
        }

        FlagType flagType = request.flagType() == null ? FlagType.OTHER : request.flagType();
        String trimmedReason = request.reason().trim();
        Instant now = clock.instant();

        // Cập nhật metadataJsonb an toàn để lưu vết cờ mới nhất
        Map<String, Object> metadata = readMetadataMap(doc.getMetadataJsonb());
        metadata.put("lastFlag", Map.of(
                "flagType", flagType.name(),
                "reason", trimmedReason,
                "flaggedBy", principal.userId().toString(),
                "flaggedAt", now.toString()
        ));
        doc.setMetadataJsonb(writeJson(metadata));
        doc.setStatus(DocumentStatus.NEEDS_REVIEW);
        doc.setUpdatedAt(now);
        documentRepository.saveAndFlush(doc);

        // Tạo thông báo trực tiếp tới Chủ sở hữu tài liệu (notifications)
        String notifTitle = "Tài liệu '" + truncateTitle(doc.getTitle()) + "' bị gắn cờ cần rà soát";
        jdbcTemplate.update(
                "INSERT INTO notifications (org_id, recipient_id, type, title, target_id, is_read, created_at) "
                        + "VALUES (?, ?, 'DOCUMENT_FLAGGED', ?, ?, FALSE, NOW())",
                orgId, doc.getOwnerId(), notifTitle, doc.getId()
        );

        auditEventService.record(
                orgId,
                principal.userId(),
                "FLAG_DOCUMENT",
                "DOCUMENT",
                doc.getId(),
                Map.of("flagType", flagType.name())
        );

        return new FlagDocumentResponse(
                doc.getId(),
                doc.getStatus(),
                flagType,
                trimmedReason,
                principal.userId(),
                now
        );
    }

    private DocumentVersionEntity resolveTargetVersion(DocumentEntity doc, UUID versionId) {
        if (versionId != null) {
            return versionRepository.findByIdAndDocumentId(versionId, doc.getId())
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND,
                            "RESOURCE_NOT_FOUND",
                            "Không tìm thấy phiên bản tài liệu yêu cầu."
                    ));
        }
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
                        "Tài liệu chưa có phiên bản nào."
                ));
    }

    private String extractExtension(String storageKey) {
        int dot = storageKey.lastIndexOf('.');
        if (dot < 0 || dot == storageKey.length() - 1) {
            return "bin";
        }
        return storageKey.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String resolveMimeType(String extension) {
        for (AllowedFileType type : AllowedFileType.values()) {
            if (type.getExtension().equals(extension)) {
                return type.getMimeType();
            }
        }
        return "application/octet-stream";
    }

    private String buildSafeDownloadFilename(String title, String versionLabel, String extension) {
        String safeBase = title == null ? "document"
                : title.replaceAll("[^a-zA-Z0-9._-]+", "-").replaceAll("^-+|-+$", "");
        if (safeBase.isBlank()) {
            safeBase = "document";
        }
        String safeVersion = versionLabel == null ? "v1" : versionLabel.replaceAll("[^a-zA-Z0-9._-]", "");
        return safeBase + "-" + safeVersion + "." + extension;
    }

    private String truncateTitle(String title) {
        if (title == null) {
            return "";
        }
        return title.length() <= 140 ? title : title.substring(0, 140) + "...";
    }

    private Map<String, Object> readMetadataMap(String raw) {
        if (raw == null || raw.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return new LinkedHashMap<>(objectMapper.readValue(raw, MAP_TYPE));
        } catch (JsonProcessingException ex) {
            return new LinkedHashMap<>();
        }
    }

    private String writeJson(Map<String, Object> map) {
        try {
            return objectMapper.writeValueAsString(map);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }
}
