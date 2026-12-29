package com.pulsewiki.rag.service;

import com.pulsewiki.audit.dto.response.OutputGuardrailResult;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.idp.service.GeminiClient;
import com.pulsewiki.rag.dto.request.HybridSearchFilter;
import com.pulsewiki.rag.dto.request.RagAskRequest;
import com.pulsewiki.rag.dto.request.RagPermissionContext;
import com.pulsewiki.rag.dto.response.HybridSearchCandidate;
import com.pulsewiki.rag.dto.response.RagAskResponse;
import com.pulsewiki.rag.dto.response.RagCitationResponse;
import com.pulsewiki.rag.dto.response.RerankedCandidate;
import com.pulsewiki.rag.dto.response.RrfCandidate;
import com.pulsewiki.rag.repository.HybridSearchRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ điều phối luồng Hỏi đáp Hybrid RAG có lọc quyền trước truy xuất (`KAN-36`, `UC-12`):
 * <ol>
 *   <li>Xác thực ngữ cảnh quyền công ty (`BR-SEC-01`, chặn {@code SYSTEM_ADMIN}).</li>
 *   <li>Kiểm tra hạn mức AI tổ chức; nếu hết hạn mức → fallback sang Keyword FTS có lọc quyền.</li>
 *   <li>Truy xuất song song FTS + pgvector (`BR-M4-01`), gộp RRF (`k=60`) và Rerank (`>= 0.45`).</li>
 *   <li>Đóng gói ngữ cảnh trong {@code <document_context>} chống Prompt Injection, ép trích dẫn {@code [1]..[n]}.</li>
 *   <li>Chạy Output Guardrail ({@link PiiScannerService#filterLlmOutput}) và trừ quota + ghi Audit Log.</li>
 *   <li>Nếu dịch vụ AI lỗi/gián đoạn → suy giảm êm về Keyword FTS ({@code fallbackMode = "FTS"}).</li>
 * </ol>
 */
@Service
public class RagService {

    private static final Logger log = LoggerFactory.getLogger(RagService.class);
    private static final int FALLBACK_FTS_LIMIT = 5;
    private static final int MAX_SNIPPET_CHARS = 360;

    private final HybridSearchRepository hybridSearchRepository;
    private final RrfFusionService rrfFusionService;
    private final RerankClient rerankClient;
    private final GeminiClient geminiClient;
    private final PiiScannerService piiScannerService;
    private final AuditEventService auditEventService;
    private final OrgQuotaService orgQuotaService;
    private final KnowledgeGapService knowledgeGapService;
    private final JdbcTemplate jdbcTemplate;

    public RagService(
            HybridSearchRepository hybridSearchRepository,
            RrfFusionService rrfFusionService,
            RerankClient rerankClient,
            GeminiClient geminiClient,
            PiiScannerService piiScannerService,
            AuditEventService auditEventService,
            OrgQuotaService orgQuotaService,
            KnowledgeGapService knowledgeGapService,
            JdbcTemplate jdbcTemplate
    ) {
        this.hybridSearchRepository = hybridSearchRepository;
        this.rrfFusionService = rrfFusionService;
        this.rerankClient = rerankClient;
        this.geminiClient = geminiClient;
        this.piiScannerService = piiScannerService;
        this.auditEventService = auditEventService;
        this.orgQuotaService = orgQuotaService;
        this.knowledgeGapService = knowledgeGapService;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Thực thi hỏi đáp Hybrid RAG cho người dùng hiện tại theo {@code UC-12}.
     */
    public RagAskResponse ask(UserPrincipal principal, RagAskRequest request) {
        RagPermissionContext context = RagPermissionContext.from(principal);
        context.requireCompanyContext();

        String question = request.question().trim();
        HybridSearchFilter filter = new HybridSearchFilter(request.departmentId(), request.docType());

        // 1. Luôn chạy FTS có lọc quyền trước để vừa phục vụ RRF vừa sẵn sàng làm nguồn Fallback
        List<HybridSearchCandidate> ftsCandidates = hybridSearchRepository.searchFullText(
                context,
                question,
                filter,
                HybridSearchRepository.DEFAULT_TOP_K
        );

        // 2. Kiểm tra hạn mức AI của tổ chức (hết hạn mức → fallback FTS thay vì lỗi 429 trắng)
        if (isAiQuotaExhausted(context.orgId())) {
            return buildFtsFallbackResponse(context, request.departmentId(), question, null, ftsCandidates, "QUOTA_EXHAUSTED");
        }

        // 3. Vector search + RRF + Rerank (suy giảm êm về FTS nếu AI Embedding / Rerank lỗi)
        float[] queryEmbedding = null;
        List<RerankedCandidate> reranked;
        try {
            queryEmbedding = geminiClient.embedQuery(question);
            List<HybridSearchCandidate> vectorCandidates = hybridSearchRepository.searchVector(
                    context,
                    queryEmbedding,
                    filter,
                    HybridSearchRepository.DEFAULT_TOP_K
            );

            List<RrfCandidate> rrfCandidates = rrfFusionService.fuse(
                    ftsCandidates,
                    vectorCandidates,
                    RrfFusionService.DEFAULT_K,
                    RrfFusionService.DEFAULT_TOP_N
            );

            reranked = rerankClient.rerank(
                    question,
                    rrfCandidates,
                    RerankClient.DEFAULT_MIN_THRESHOLD,
                    RerankClient.DEFAULT_TOP_N
            );
        } catch (ApiException ex) {
            if ("AI_SERVICE_UNAVAILABLE".equals(ex.getErrorCode())) {
                return buildFtsFallbackResponse(context, request.departmentId(), question, queryEmbedding, ftsCandidates, "AI_RETRIEVAL_UNAVAILABLE");
            }
            throw ex;
        } catch (Exception ex) {
            log.warn("Lỗi truy xuất AI RAG ({}), chuyển sang fallback FTS.", ex.getClass().getSimpleName());
            return buildFtsFallbackResponse(context, request.departmentId(), question, queryEmbedding, ftsCandidates, "AI_RETRIEVAL_ERROR");
        }

        // 4. Không có đoạn trích nào đạt ngưỡng tin cậy 0.45 → ghi nhận/gom nhóm Knowledge Gap, không bịa
        if (reranked.isEmpty()) {
            UUID gapId = knowledgeGapService.recordOrMergeGap(context, request.departmentId(), question, queryEmbedding);
            recordAiAudit(context, 0, null, List.of());
            return new RagAskResponse(
                    "Không tìm thấy tài liệu xác thực phù hợp trong phạm vi quyền truy cập của bạn.",
                    List.of(),
                    null,
                    gapId,
                    false
            );
        }

        // 5. Đóng gói <document_context> & gọi Gemini sinh câu trả lời có trích dẫn [1]..[n]
        String wrappedContexts = buildWrappedContexts(reranked);
        String rawAnswer;
        try {
            rawAnswer = geminiClient.generateRagAnswer(question, wrappedContexts);
        } catch (ApiException ex) {
            if ("AI_SERVICE_UNAVAILABLE".equals(ex.getErrorCode())) {
                return buildFtsFallbackResponse(context, request.departmentId(), question, queryEmbedding, ftsCandidates, "AI_GENERATION_UNAVAILABLE");
            }
            throw ex;
        }

        // 6. Output Guardrail lọc sạch PII trên câu trả lời AI & trích dẫn
        OutputGuardrailResult guardrail = piiScannerService.filterLlmOutput(rawAnswer);
        List<RagCitationResponse> citations = buildCitationsFromReranked(reranked);

        incrementAiUsageAtomic(context.orgId());
        recordAiAudit(
                context,
                citations.size(),
                null,
                citations.stream().map(RagCitationResponse::documentId).distinct().toList()
        );

        return new RagAskResponse(
                guardrail.safeOutput(),
                citations,
                null,
                null,
                true
        );
    }

    private boolean isAiQuotaExhausted(UUID orgId) {
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        Integer used = jdbcTemplate.queryForObject(
                "SELECT ai_used_count FROM organizations WHERE id = ?",
                Integer.class,
                orgId
        );
        int currentUsed = used == null ? 0 : used;
        return currentUsed >= limits.monthlyAiQuota();
    }

    private void incrementAiUsageAtomic(UUID orgId) {
        jdbcTemplate.update(
                "UPDATE organizations SET ai_used_count = ai_used_count + 1 WHERE id = ?",
                orgId
        );
    }

    private RagAskResponse buildFtsFallbackResponse(
            RagPermissionContext context,
            UUID requestedDepartmentId,
            String question,
            float[] queryEmbedding,
            List<HybridSearchCandidate> ftsCandidates,
            String reason
    ) {
        List<HybridSearchCandidate> topFts = ftsCandidates.stream()
                .limit(FALLBACK_FTS_LIMIT)
                .toList();

        List<RagCitationResponse> citations = new ArrayList<>(topFts.size());
        for (int i = 0; i < topFts.size(); i++) {
            citations.add(toCitation(i + 1, topFts.get(i), topFts.get(i).score()));
        }

        UUID gapId = null;
        if (topFts.isEmpty()) {
            gapId = knowledgeGapService.recordOrMergeGap(
                    context,
                    requestedDepartmentId,
                    question,
                    queryEmbedding
            );
        }

        String message = topFts.isEmpty()
                ? "Chế độ tìm kiếm từ khóa (AI đang tạm bận/hết hạn mức): không tìm thấy tài liệu khớp từ khóa trong phạm vi quyền của bạn."
                : "Chế độ tìm kiếm từ khóa (AI đang tạm bận/hết hạn mức): đã tìm thấy "
                + topFts.size() + " đoạn tài liệu liên quan bên dưới.";

        recordAiAudit(
                context,
                citations.size(),
                "FTS:" + reason,
                citations.stream().map(RagCitationResponse::documentId).distinct().toList()
        );

        return new RagAskResponse(
                message,
                citations,
                "FTS",
                gapId,
                !topFts.isEmpty()
        );
    }

    private String buildWrappedContexts(List<RerankedCandidate> reranked) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < reranked.size(); i++) {
            HybridSearchCandidate c = reranked.get(i).candidate();
            String safeContent = piiScannerService.filterLlmOutput(c.content()).safeOutput();
            String section = c.sectionTitle() == null ? "" : c.sectionTitle().replace("\"", "'");
            String title = c.documentTitle() == null ? "" : c.documentTitle().replace("\"", "'");

            sb.append("<document_context id=\"")
                    .append(i + 1)
                    .append("\" title=\"")
                    .append(title)
                    .append("\" section=\"")
                    .append(section)
                    .append("\">\n")
                    .append(safeContent)
                    .append("\n</document_context>\n\n");
        }
        return sb.toString();
    }

    private List<RagCitationResponse> buildCitationsFromReranked(List<RerankedCandidate> reranked) {
        List<RagCitationResponse> citations = new ArrayList<>(reranked.size());
        for (int i = 0; i < reranked.size(); i++) {
            RerankedCandidate item = reranked.get(i);
            citations.add(toCitation(i + 1, item.candidate(), item.rerankScore()));
        }
        return citations;
    }

    private RagCitationResponse toCitation(int index, HybridSearchCandidate c, double score) {
        String sanitizedContent = piiScannerService.filterLlmOutput(c.content()).safeOutput();
        String snippet = sanitizedContent.length() > MAX_SNIPPET_CHARS
                ? sanitizedContent.substring(0, MAX_SNIPPET_CHARS) + "..."
                : sanitizedContent;

        return new RagCitationResponse(
                index,
                c.documentId(),
                c.versionId(),
                c.documentTitle(),
                c.versionLabel(),
                c.pageNumber(),
                c.sectionTitle(),
                snippet,
                c.documentStatus(),
                buildStatusWarning(c.documentStatus()),
                score
        );
    }

    private static String buildStatusWarning(DocumentStatus status) {
        if (status == DocumentStatus.NEEDS_REVIEW) {
            return "Tài liệu nguồn đang chờ rà soát lại độ chính xác.";
        }
        if (status == DocumentStatus.CONFLICT) {
            return "Tài liệu nguồn đang có xung đột nội dung với tài liệu khác.";
        }
        return null;
    }

    private void recordAiAudit(
            RagPermissionContext context,
            int citationCount,
            String fallbackReason,
            List<UUID> documentIds
    ) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("citationCount", citationCount);
        metadata.put("documentCount", documentIds.size());
        metadata.put("fallbackMode", fallbackReason);
        auditEventService.record(
                context.orgId(),
                context.userId(),
                "AI_QUERY",
                "RAG_QUERY",
                null,
                metadata
        );
    }
}
