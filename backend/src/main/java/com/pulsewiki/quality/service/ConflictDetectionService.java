package com.pulsewiki.quality.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.service.DocumentAccessService;
import com.pulsewiki.idp.service.GeminiClient;
import com.pulsewiki.quality.dto.request.CheckImpactRequest;
import com.pulsewiki.quality.dto.response.CheckImpactResponse;
import com.pulsewiki.quality.dto.response.DetectedProposalSummary;
import com.pulsewiki.quality.model.entity.ChangeProposalEntity;
import com.pulsewiki.quality.model.enums.ProposalStatus;
import com.pulsewiki.quality.model.enums.ProposalType;
import com.pulsewiki.quality.repository.ChangeProposalRepository;
import com.pulsewiki.rag.dto.request.HybridSearchFilter;
import com.pulsewiki.rag.dto.request.RagPermissionContext;
import com.pulsewiki.rag.dto.response.HybridSearchCandidate;
import com.pulsewiki.rag.repository.HybridSearchRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Dịch vụ Kiểm tra Tác động, Phát hiện Mâu thuẫn &amp; Sinh {@code Change Proposal} (`UC-16`, `KAN-42`):
 * <ol>
 *   <li>Chỉ cho phép {@code EDITOR}, {@code DOC_OWNER}, {@code COMPANY_ADMIN} (chặn {@code VIEWER} &amp; {@code SYSTEM_ADMIN}).</li>
 *   <li>Chạy {@code PiiScannerService} Pre-LLM trước khi gọi Gemini (`BR-SEC-03` / `UC-20`).</li>
 *   <li>Tìm tối đa 5 tài liệu {@code VERIFIED / NEEDS_REVIEW} có {@code ai_indexable = true} trong phạm vi quyền.</li>
 *   <li>Gọi Gemini đối chiếu mâu thuẫn ngoài DB transaction (`BR-CONS-01`).</li>
 *   <li>Lưu/cập nhật {@code change_proposals (PENDING)} gắn chặt {@code base_version_id}, chuyển tài liệu đích
 *       sang {@code CONFLICT}, gửi {@code notification} tới {@code Doc Owner} và ghi Audit Log.</li>
 * </ol>
 */
@Service
public class ConflictDetectionService {

    private static final Logger log = LoggerFactory.getLogger(ConflictDetectionService.class);
    private static final int MAX_CANDIDATE_DOCS = 5;

    private final DocumentAccessService documentAccessService;
    private final HybridSearchRepository hybridSearchRepository;
    private final ChangeProposalRepository changeProposalRepository;
    private final GeminiClient geminiClient;
    private final PiiScannerService piiScannerService;
    private final OrgQuotaService orgQuotaService;
    private final AuditEventService auditEventService;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public ConflictDetectionService(
            DocumentAccessService documentAccessService,
            HybridSearchRepository hybridSearchRepository,
            ChangeProposalRepository changeProposalRepository,
            GeminiClient geminiClient,
            PiiScannerService piiScannerService,
            OrgQuotaService orgQuotaService,
            AuditEventService auditEventService,
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper
    ) {
        this.documentAccessService = documentAccessService;
        this.hybridSearchRepository = hybridSearchRepository;
        this.changeProposalRepository = changeProposalRepository;
        this.geminiClient = geminiClient;
        this.piiScannerService = piiScannerService;
        this.orgQuotaService = orgQuotaService;
        this.auditEventService = auditEventService;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * Phân tích tác động của nguồn thay đổi mới và sinh {@code Change Proposal} nếu phát hiện mâu thuẫn.
     */
    public CheckImpactResponse checkImpact(UserPrincipal principal, CheckImpactRequest request) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null
                || principal.role() == Role.VIEWER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Chỉ Editor, Doc Owner hoặc Company Admin mới được phép kiểm tra tác động mâu thuẫn."
            );
        }
        UUID orgId = principal.orgId();

        // 1. Nạp nguồn thay đổi (từ sourceDocumentId hoặc sourceText)
        UUID sourceDocId = request.sourceDocumentId();
        String sourceTitle;
        String rawSourceText;

        if (sourceDocId != null) {
            DocumentEntity sourceDoc = documentAccessService.loadActiveDocumentInOrg(sourceDocId, orgId);
            documentAccessService.assertCanRead(principal, sourceDoc);
            if (!sourceDoc.isAiIndexable()) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "AUTH_FORBIDDEN",
                        "Tài liệu bảo mật không cho phép xử lý bằng AI."
                );
            }
            sourceTitle = sourceDoc.getTitle();
            rawSourceText = sourceDoc.getCurrentVersionId() == null
                    ? ""
                    : jdbcTemplate.queryForObject(
                            "SELECT content_markdown FROM document_versions WHERE id = ? AND document_id = ?",
                            String.class,
                            sourceDoc.getCurrentVersionId(),
                            sourceDocId
                    );
        } else {
            sourceTitle = (request.sourceTitle() == null || request.sourceTitle().isBlank())
                    ? "Nội dung thay đổi mới"
                    : request.sourceTitle().trim();
            rawSourceText = request.sourceText();
        }

        if (rawSourceText == null || rawSourceText.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Vui lòng cung cấp nội dung thay đổi hoặc tài liệu nguồn để kiểm tra tác động."
            );
        }

        // 2. Pre-LLM PII Scan theo chính sách công ty (UC-20)
        PiiPolicy orgPolicy = loadOrgPiiPolicy(orgId);
        PiiScanResult sourcePii = piiScannerService.scanAndEnforce(rawSourceText, orgPolicy);
        if (!sourcePii.aiAllowed() || sourcePii.sanitizedTextForAi() == null) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "PII_BLOCKED",
                    "Nội dung chứa dữ liệu nhạy cảm không được phép gửi qua AI."
            );
        }
        String safeSourceText = sourcePii.sanitizedTextForAi();

        // 3. Tìm tối đa 5 tài liệu VERIFIED / NEEDS_REVIEW có ai_indexable = true trong phạm vi quyền
        RagPermissionContext ragContext = RagPermissionContext.from(principal);
        List<HybridSearchCandidate> ftsMatches = hybridSearchRepository.searchFullText(
                ragContext,
                sourceTitle + " " + safeSourceText.substring(0, Math.min(safeSourceText.length(), 400)),
                HybridSearchFilter.empty(),
                20
        );

        Map<UUID, HybridSearchCandidate> uniqueCandidates = new LinkedHashMap<>();
        for (HybridSearchCandidate candidate : ftsMatches) {
            if (sourceDocId != null && sourceDocId.equals(candidate.documentId())) {
                continue;
            }
            if (candidate.documentStatus() != DocumentStatus.VERIFIED
                    && candidate.documentStatus() != DocumentStatus.NEEDS_REVIEW) {
                continue;
            }
            uniqueCandidates.putIfAbsent(candidate.documentId(), candidate);
            if (uniqueCandidates.size() >= MAX_CANDIDATE_DOCS) {
                break;
            }
        }

        if (uniqueCandidates.isEmpty()) {
            return new CheckImpactResponse(0, List.of());
        }

        // 4. Kiểm tra hạn mức AI & gọi Gemini đối chiếu ngoài transaction (BR-CONS-01)
        ensureAiQuotaAvailable(orgId);

        List<String> wrappedCandidates = new ArrayList<>(uniqueCandidates.size());
        for (HybridSearchCandidate c : uniqueCandidates.values()) {
            String safeCandidateText = piiScannerService.scan(c.content(), PiiPolicy.MASK_BEFORE_AI)
                    .sanitizedTextForAi();
            String safeTitle = c.documentTitle() == null ? "" : c.documentTitle().replace("\"", "'");
            wrappedCandidates.add(
                    "<document_context id=\"" + c.documentId() + "\" title=\"" + safeTitle + "\">\n"
                            + safeCandidateText
                            + "\n</document_context>"
            );
        }

        String rawConflictJson = geminiClient.detectDocumentConflicts(sourceTitle, safeSourceText, wrappedCandidates);
        List<ParsedConflict> detected = parseConflicts(rawConflictJson);

        // 5. Lưu / cập nhật ChangeProposal (PENDING), đánh dấu CONFLICT & thông báo Doc Owner
        List<DetectedProposalSummary> summaries = new ArrayList<>();
        for (ParsedConflict item : detected) {
            HybridSearchCandidate target = uniqueCandidates.get(item.documentId());
            if (target == null || !item.hasConflict()) {
                continue;
            }

            String safeReason = piiScannerService.filterLlmOutput(item.reason()).safeOutput();
            String safeBefore = piiScannerService.filterLlmOutput(item.diffBefore()).safeOutput();
            String safeAfter = piiScannerService.filterLlmOutput(item.diffAfter()).safeOutput();

            Optional<ChangeProposalEntity> existingOpt = changeProposalRepository
                    .findTopByDocumentIdAndSourceDocumentIdAndStatusOrderByCreatedAtDesc(
                            target.documentId(),
                            sourceDocId,
                            ProposalStatus.PENDING
                    );

            boolean updatedExisting = existingOpt.isPresent();
            ChangeProposalEntity proposal = existingOpt.orElseGet(ChangeProposalEntity::new);
            proposal.setOrgId(orgId);
            proposal.setDocumentId(target.documentId());
            proposal.setBaseVersionId(target.versionId());
            proposal.setSourceDocumentId(sourceDocId);
            proposal.setProposalType(item.proposalType());
            proposal.setReason(safeReason);
            proposal.setDiffBefore(safeBefore);
            proposal.setDiffAfter(safeAfter);
            proposal.setStatus(ProposalStatus.PENDING);

            ChangeProposalEntity saved = changeProposalRepository.save(proposal);

            jdbcTemplate.update(
                    "UPDATE documents SET status = 'CONFLICT', updated_at = NOW() WHERE id = ? AND org_id = ?",
                    target.documentId(),
                    orgId
            );

            UUID ownerId = jdbcTemplate.queryForObject(
                    "SELECT owner_id FROM documents WHERE id = ? AND org_id = ?",
                    UUID.class,
                    target.documentId(),
                    orgId
            );
            if (ownerId != null) {
                jdbcTemplate.update(
                        "INSERT INTO notifications (org_id, recipient_id, type, title, target_id) VALUES (?, ?, 'CONFLICT_DETECTED', ?, ?)",
                        orgId,
                        ownerId,
                        "Phát hiện mâu thuẫn nội dung trên tài liệu: " + target.documentTitle(),
                        saved.getId()
                );
            }

            summaries.add(new DetectedProposalSummary(
                    saved.getId(),
                    target.documentId(),
                    target.documentTitle(),
                    saved.getProposalType(),
                    saved.getStatus(),
                    saved.getReason(),
                    updatedExisting
            ));
        }

        jdbcTemplate.update("UPDATE organizations SET ai_used_count = ai_used_count + 1 WHERE id = ?", orgId);
        auditEventService.record(
                orgId,
                principal.userId(),
                "AI_CHECK_IMPACT",
                "ORGANIZATION",
                orgId,
                Map.of(
                        "scannedDocumentsCount", uniqueCandidates.size(),
                        "proposalsCreatedOrUpdated", summaries.size()
                )
        );

        return new CheckImpactResponse(uniqueCandidates.size(), summaries);
    }

    private PiiPolicy loadOrgPiiPolicy(UUID orgId) {
        try {
            String raw = jdbcTemplate.queryForObject(
                    "SELECT settings_jsonb->>'pii_policy' FROM organizations WHERE id = ?",
                    String.class,
                    orgId
            );
            if (raw != null && !raw.isBlank()) {
                return PiiPolicy.valueOf(raw.trim());
            }
        } catch (Exception ignored) {
            // Fallback mặc định an toàn
        }
        return PiiPolicy.MASK_BEFORE_AI;
    }

    private void ensureAiQuotaAvailable(UUID orgId) {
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
    }

    private List<ParsedConflict> parseConflicts(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            String cleaned = rawJson.trim();
            if (cleaned.startsWith("```")) {
                cleaned = cleaned.replaceAll("^```(?:json)?\\s*", "").replaceAll("\\s*```$", "");
            }
            JsonNode root = objectMapper.readTree(cleaned);
            if (!root.isArray()) {
                return List.of();
            }
            List<ParsedConflict> list = new ArrayList<>();
            for (JsonNode node : root) {
                String docIdStr = node.path("documentId").asText("");
                if (docIdStr.isBlank()) continue;
                UUID docId = UUID.fromString(docIdStr.trim());
                boolean hasConflict = node.path("hasConflict").asBoolean(false);
                String typeStr = node.path("proposalType").asText("CONFLICT");
                ProposalType type;
                try {
                    type = ProposalType.valueOf(typeStr.trim().toUpperCase());
                } catch (Exception e) {
                    type = ProposalType.CONFLICT;
                }
                String reason = node.path("reason").asText("Phát hiện nội dung cần cập nhật theo quy định mới.");
                String diffBefore = node.path("diffBefore").asText("");
                String diffAfter = node.path("diffAfter").asText("");
                list.add(new ParsedConflict(docId, hasConflict, type, reason, diffBefore, diffAfter));
            }
            return list;
        } catch (Exception ex) {
            log.warn("Không thể phân tích JSON kết quả phát hiện mâu thuẫn: {}", ex.getClass().getSimpleName());
            return List.of();
        }
    }

    private record ParsedConflict(
            UUID documentId,
            boolean hasConflict,
            ProposalType proposalType,
            String reason,
            String diffBefore,
            String diffAfter
    ) {
    }
}
