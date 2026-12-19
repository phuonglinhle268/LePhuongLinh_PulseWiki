package com.pulsewiki.document.service;

import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.response.DocumentAiSummaryResponse;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.entity.DocumentVersionEntity;
import com.pulsewiki.document.repository.DocumentVersionRepository;
import com.pulsewiki.idp.service.GeminiClient;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ tóm tắt tài liệu dài bằng AI (`UC-14`, `KAN-39`):
 * <ul>
 *   <li>Kiểm tra quyền đọc và chặn nếu {@code ai_indexable == false}.</li>
 *   <li>Ưu tiên trả cache {@code document_versions.ai_summary} không tốn quota.</li>
 *   <li>Nếu chưa có cache: kiểm tra hạn mức AI, che mờ PII cục bộ trước khi gọi Gemini,
 *       lưu cache, trừ quota và ghi Audit Log (tách transaction khỏi HTTP AI theo {@code BR-CONS-01}).</li>
 * </ul>
 */
@Service
public class DocumentSummaryService {

    private final DocumentAccessService documentAccessService;
    private final DocumentVersionRepository documentVersionRepository;
    private final GeminiClient geminiClient;
    private final PiiScannerService piiScannerService;
    private final OrgQuotaService orgQuotaService;
    private final AuditEventService auditEventService;
    private final JdbcTemplate jdbcTemplate;

    public DocumentSummaryService(
            DocumentAccessService documentAccessService,
            DocumentVersionRepository documentVersionRepository,
            GeminiClient geminiClient,
            PiiScannerService piiScannerService,
            OrgQuotaService orgQuotaService,
            AuditEventService auditEventService,
            JdbcTemplate jdbcTemplate
    ) {
        this.documentAccessService = documentAccessService;
        this.documentVersionRepository = documentVersionRepository;
        this.geminiClient = geminiClient;
        this.piiScannerService = piiScannerService;
        this.orgQuotaService = orgQuotaService;
        this.auditEventService = auditEventService;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Tóm tắt phiên bản hiện hành (hoặc {@code versionId} chỉ định) của tài liệu theo {@code UC-14}.
     */
    public DocumentAiSummaryResponse summarize(UserPrincipal principal, UUID documentId, UUID versionId) {
        UUID orgId = documentAccessService.requireCompanyOrgId(principal);
        DocumentEntity doc = documentAccessService.loadActiveDocumentInOrg(documentId, orgId);
        documentAccessService.assertCanRead(principal, doc);

        if (!doc.isAiIndexable()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Tài liệu bảo mật không cho phép xử lý bằng AI."
            );
        }

        UUID targetVersionId = versionId != null ? versionId : doc.getCurrentVersionId();
        DocumentVersionEntity version = targetVersionId == null
                ? null
                : documentVersionRepository.findByIdAndDocumentId(targetVersionId, doc.getId()).orElse(null);

        if (version == null) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "RESOURCE_NOT_FOUND",
                    "Không tìm thấy phiên bản tài liệu để tóm tắt."
            );
        }

        // Cache hit -> trả ngay không tốn quota và không gọi AI API
        if (version.getAiSummary() != null && !version.getAiSummary().isBlank()) {
            return new DocumentAiSummaryResponse(
                    doc.getId(),
                    version.getId(),
                    version.getVersionLabel(),
                    version.getAiSummary(),
                    true
            );
        }

        // Kiểm tra hạn mức AI trước khi gọi Gemini
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        Integer usedObj = jdbcTemplate.queryForObject(
                "SELECT ai_used_count FROM organizations WHERE id = ?",
                Integer.class,
                orgId
        );
        int used = usedObj == null ? 0 : usedObj;
        if (used >= limits.monthlyAiQuota()) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "QUOTA_EXCEEDED",
                    "Tổ chức đã hết hạn mức lượt AI trong tháng.",
                    Map.of("quotaType", "AI_QUERY", "limit", limits.monthlyAiQuota(), "used", used)
            );
        }

        // Pre-LLM PII masking cục bộ trước khi gửi sang Gemini API
        PiiScanResult masked = piiScannerService.scan(version.getContentMarkdown(), PiiPolicy.MASK_BEFORE_AI);
        String rawSummary = geminiClient.summarizeDocument(doc.getTitle(), masked.sanitizedTextForAi());
        String safeSummary = piiScannerService.filterLlmOutput(rawSummary).safeOutput();

        // Lưu cache & trừ quota sau khi HTTP AI hoàn tất (không giữ transaction khi gọi AI)
        version.setAiSummary(safeSummary);
        documentVersionRepository.save(version);
        jdbcTemplate.update("UPDATE organizations SET ai_used_count = ai_used_count + 1 WHERE id = ?", orgId);

        auditEventService.record(
                orgId,
                principal.userId(),
                "AI_SUMMARIZE",
                "DOCUMENT",
                doc.getId(),
                Map.of("versionId", version.getId().toString(), "versionLabel", version.getVersionLabel())
        );

        return new DocumentAiSummaryResponse(
                doc.getId(),
                version.getId(),
                version.getVersionLabel(),
                safeSummary,
                false
        );
    }
}
