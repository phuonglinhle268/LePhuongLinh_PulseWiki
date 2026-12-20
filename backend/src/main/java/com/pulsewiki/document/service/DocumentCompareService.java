package com.pulsewiki.document.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.response.DiffChangeType;
import com.pulsewiki.document.dto.response.DiffLineItem;
import com.pulsewiki.document.dto.response.DocumentCompareResponse;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.entity.DocumentVersionEntity;
import com.pulsewiki.document.repository.DocumentVersionRepository;
import com.pulsewiki.idp.service.GeminiClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ so sánh 2 phiên bản tài liệu (`UC-15`, `KAN-40`):
 * <ul>
 *   <li>Luôn tính <b>Line-level Diff</b> cục bộ bằng thuật toán LCS (hoạt động ngay cả khi
 *       {@code ai_indexable = false}, hết quota hoặc AI gián đoạn).</li>
 *   <li>Nếu {@code ai_indexable == true} và còn quota AI → che mờ PII cục bộ trước khi gọi Gemini
 *       sinh phần giải thích thay đổi có ý nghĩa (Semantic Diff).</li>
 * </ul>
 */
@Service
public class DocumentCompareService {

    private static final Logger log = LoggerFactory.getLogger(DocumentCompareService.class);

    private final DocumentAccessService documentAccessService;
    private final DocumentVersionRepository documentVersionRepository;
    private final GeminiClient geminiClient;
    private final PiiScannerService piiScannerService;
    private final OrgQuotaService orgQuotaService;
    private final AuditEventService auditEventService;
    private final JdbcTemplate jdbcTemplate;

    public DocumentCompareService(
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
     * So sánh hai phiên bản {@code fromVersionId} và {@code toVersionId} thuộc cùng một tài liệu.
     */
    public DocumentCompareResponse compare(
            UserPrincipal principal,
            UUID documentId,
            UUID fromVersionId,
            UUID toVersionId
    ) {
        UUID orgId = documentAccessService.requireCompanyOrgId(principal);
        DocumentEntity doc = documentAccessService.loadActiveDocumentInOrg(documentId, orgId);
        documentAccessService.assertCanRead(principal, doc);

        DocumentVersionEntity fromVersion = loadVersion(fromVersionId, doc.getId());
        DocumentVersionEntity toVersion = loadVersion(toVersionId, doc.getId());

        List<DiffLineItem> lineDiffs = computeLineDiff(
                fromVersion.getContentMarkdown(),
                toVersion.getContentMarkdown()
        );

        int addedLines = (int) lineDiffs.stream().filter(d -> d.type() == DiffChangeType.ADDED).count();
        int removedLines = (int) lineDiffs.stream().filter(d -> d.type() == DiffChangeType.REMOVED).count();

        String semanticSummary = null;
        String semanticDiffNote = null;

        if (addedLines == 0 && removedLines == 0) {
            semanticSummary = "Hai phiên bản có nội dung giống hệt nhau.";
        } else if (!doc.isAiIndexable()) {
            semanticDiffNote = "Tài liệu bảo mật không cho phép phân tích ngữ nghĩa bằng AI (chỉ hiển thị Diff từng dòng cục bộ).";
        } else if (isAiQuotaExhausted(orgId)) {
            semanticDiffNote = "Tổ chức đã hết hạn mức lượt AI trong tháng (chỉ hiển thị Diff từng dòng cục bộ).";
        } else {
            try {
                String safeFrom = piiScannerService.scan(fromVersion.getContentMarkdown(), PiiPolicy.MASK_BEFORE_AI)
                        .sanitizedTextForAi();
                String safeTo = piiScannerService.scan(toVersion.getContentMarkdown(), PiiPolicy.MASK_BEFORE_AI)
                        .sanitizedTextForAi();
                String rawSemantic = geminiClient.explainVersionDiff(
                        doc.getTitle(),
                        fromVersion.getVersionLabel(),
                        safeFrom,
                        toVersion.getVersionLabel(),
                        safeTo
                );
                semanticSummary = piiScannerService.filterLlmOutput(rawSemantic).safeOutput();
                jdbcTemplate.update("UPDATE organizations SET ai_used_count = ai_used_count + 1 WHERE id = ?", orgId);
            } catch (Exception ex) {
                log.warn("Semantic Diff AI tạm thời không khả dụng ({}), giữ nguyên Line-level Diff.", ex.getClass().getSimpleName());
                semanticDiffNote = "Dịch vụ AI tạm thời không khả dụng (chỉ hiển thị Diff từng dòng cục bộ).";
            }
        }

        auditEventService.record(
                orgId,
                principal.userId(),
                "AI_COMPARE",
                "DOCUMENT",
                doc.getId(),
                Map.of(
                        "fromVersionId", fromVersion.getId().toString(),
                        "toVersionId", toVersion.getId().toString(),
                        "addedLines", addedLines,
                        "removedLines", removedLines
                )
        );

        return new DocumentCompareResponse(
                doc.getId(),
                fromVersion.getId(),
                fromVersion.getVersionLabel(),
                toVersion.getId(),
                toVersion.getVersionLabel(),
                addedLines,
                removedLines,
                lineDiffs,
                semanticSummary,
                semanticDiffNote
        );
    }

    private DocumentVersionEntity loadVersion(UUID versionId, UUID documentId) {
        if (versionId == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không tìm thấy phiên bản tài liệu.");
        }
        return documentVersionRepository.findByIdAndDocumentId(versionId, documentId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy phiên bản tài liệu."
                ));
    }

    private boolean isAiQuotaExhausted(UUID orgId) {
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        Integer usedObj = jdbcTemplate.queryForObject(
                "SELECT ai_used_count FROM organizations WHERE id = ?",
                Integer.class,
                orgId
        );
        int used = usedObj == null ? 0 : usedObj;
        return used >= limits.monthlyAiQuota();
    }

    /**
     * Tính toán Line-level Diff cục bộ bằng quy hoạch động LCS (Longest Common Subsequence).
     */
    static List<DiffLineItem> computeLineDiff(String fromText, String toText) {
        String[] a = splitLines(fromText);
        String[] b = splitLines(toText);
        int m = a.length;
        int n = b.length;

        int[][] dp = new int[m + 1][n + 1];
        for (int i = m - 1; i >= 0; i--) {
            for (int j = n - 1; j >= 0; j--) {
                if (a[i].equals(b[j])) {
                    dp[i][j] = dp[i + 1][j + 1] + 1;
                } else {
                    dp[i][j] = Math.max(dp[i + 1][j], dp[i][j + 1]);
                }
            }
        }

        List<DiffLineItem> result = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < m && j < n) {
            if (a[i].equals(b[j])) {
                result.add(new DiffLineItem(DiffChangeType.UNCHANGED, i + 1, j + 1, a[i]));
                i++;
                j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                result.add(new DiffLineItem(DiffChangeType.REMOVED, i + 1, null, a[i]));
                i++;
            } else {
                result.add(new DiffLineItem(DiffChangeType.ADDED, null, j + 1, b[j]));
                j++;
            }
        }
        while (i < m) {
            result.add(new DiffLineItem(DiffChangeType.REMOVED, i + 1, null, a[i]));
            i++;
        }
        while (j < n) {
            result.add(new DiffLineItem(DiffChangeType.ADDED, null, j + 1, b[j]));
            j++;
        }
        return Collections.unmodifiableList(result);
    }

    private static String[] splitLines(String text) {
        if (text == null || text.isEmpty()) {
            return new String[0];
        }
        return text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
    }
}
