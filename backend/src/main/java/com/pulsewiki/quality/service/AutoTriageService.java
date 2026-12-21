package com.pulsewiki.quality.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.quality.dto.request.AutoTriageRequest;
import com.pulsewiki.quality.dto.response.AutoTriageResult;
import com.pulsewiki.quality.dto.response.ScorecardCriterionResult;
import com.pulsewiki.quality.model.enums.ImpactLevel;
import com.pulsewiki.quality.model.enums.TriageCriterionCode;
import com.pulsewiki.quality.model.enums.TriageLevel;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Dịch vụ chấm AI Pre-Check Scorecard 5 tiêu chí và phân luồng 3 mức duyệt ({@code Auto-Triage})
 * theo đặc tả {@code UC-17B} &amp; {@code AT-14} (KAN-41):
 * <ol>
 *   <li>{@code PII_SAFE}: Không chứa CCCD, SĐT, STK, bảng lương cá nhân.</li>
 *   <li>{@code META_COMPLETE}: Đầy đủ tiêu đề, loại tài liệu, phòng ban, mức bảo mật và ngày hiệu lực.</li>
 *   <li>{@code NO_CONFLICT}: Không phát hiện mâu thuẫn với tài liệu {@code VERIFIED} khác.</li>
 *   <li>{@code IMPACT_LEVEL}: Đánh giá mức độ thay đổi ({@code MINOR} vs {@code MAJOR}).</li>
 *   <li>{@code STRUCT_CLEAR}: Cấu trúc Markdown/đề mục rõ ràng, sạch cho RAG.</li>
 * </ol>
 */
@Service
public class AutoTriageService {

    private static final Pattern NUMBER_TOKEN_PATTERN = Pattern.compile("\\b\\d+(?:[.,]\\d+)*%?\\b");
    private static final Pattern HEADING_OR_LIST_PATTERN = Pattern.compile("(?m)^(#{1,3}\\s+|\\d+\\.\\s+|[-*]\\s+).+");
    private static final List<String> CRITICAL_KEYWORDS = List.of(
            "bắt buộc", "phạt", "miễn", "tối đa", "tối thiểu", "phê duyệt", "chấm dứt", "hợp đồng", "lương"
    );

    private final PiiScannerService piiScannerService;
    private final ObjectMapper objectMapper;

    public AutoTriageService(PiiScannerService piiScannerService, ObjectMapper objectMapper) {
        this.piiScannerService = piiScannerService;
        this.objectMapper = objectMapper;
    }

    /**
     * Chấm điểm 5 tiêu chí và xác định mức luồng duyệt ({@code AUTO_APPROVE / QUICK_REVIEW / STRICT_REVIEW}).
     */
    public AutoTriageResult evaluate(AutoTriageRequest request) {
        String newContent = request.newContent() == null ? "" : request.newContent();
        PiiPolicy policy = request.piiPolicy() == null ? PiiPolicy.MASK_BEFORE_AI : request.piiPolicy();

        // 1. PII_SAFE
        PiiScanResult piiScan = piiScannerService.scan(newContent, policy);
        boolean piiSafe = !piiScan.piiDetected() && !piiScan.payrollDetected();

        // 2. META_COMPLETE
        boolean metaComplete = request.title() != null && !request.title().isBlank()
                && request.docType() != null
                && request.departmentId() != null
                && request.securityLevel() != null
                && request.effectiveDate() != null;

        // 3. NO_CONFLICT
        boolean noConflict = !request.hasConflict();

        // 4. IMPACT_LEVEL (MINOR vs MAJOR)
        boolean isNewDocument = request.previousContent() == null;
        ImpactLevel impactLevel = isNewDocument
                ? ImpactLevel.MAJOR
                : assessImpactLevel(request.previousContent(), newContent);
        boolean impactPassed = !isNewDocument && impactLevel == ImpactLevel.MINOR;

        // 5. STRUCT_CLEAR
        boolean structClear = isStructureClear(newContent);

        List<ScorecardCriterionResult> criteria = List.of(
                new ScorecardCriterionResult(
                        TriageCriterionCode.PII_SAFE,
                        "An toàn PII & Lương cá nhân",
                        piiSafe,
                        piiSafe ? "Không phát hiện dữ liệu nhạy cảm/bảng lương." : "Phát hiện thông tin cá nhân hoặc bảng lương."
                ),
                new ScorecardCriterionResult(
                        TriageCriterionCode.META_COMPLETE,
                        "Đầy đủ Metadata chuẩn",
                        metaComplete,
                        metaComplete ? "Đầy đủ tiêu đề, loại, phòng ban, bảo mật và ngày hiệu lực." : "Thiếu một phần metadata bắt buộc (VD: ngày hiệu lực)."
                ),
                new ScorecardCriterionResult(
                        TriageCriterionCode.NO_CONFLICT,
                        "Không mâu thuẫn quy định hiện hành",
                        noConflict,
                        noConflict ? "Không ghi nhận xung đột với tài liệu đã xác nhận." : "Phát hiện mâu thuẫn với tài liệu hiện hành."
                ),
                new ScorecardCriterionResult(
                        TriageCriterionCode.IMPACT_LEVEL,
                        "Mức độ thay đổi (MINOR/MAJOR)",
                        impactPassed,
                        isNewDocument
                                ? "Tài liệu mới hoàn toàn (cần kiểm duyệt)."
                                : (impactLevel == ImpactLevel.MINOR
                                        ? "Thay đổi nhỏ (MINOR: chính tả, định dạng, diễn đạt)."
                                        : "Thay đổi trọng yếu (MAJOR: con số, hạn mức hoặc điều khoản).")
                ),
                new ScorecardCriterionResult(
                        TriageCriterionCode.STRUCT_CLEAR,
                        "Cấu trúc chuẩn RAG",
                        structClear,
                        structClear ? "Đề mục/đoạn văn rõ ràng, sẵn sàng lập chỉ mục." : "Nội dung quá ngắn hoặc thiếu phân đoạn/đề mục."
                )
        );

        int passedCount = (int) criteria.stream().filter(ScorecardCriterionResult::passed).count();

        // Phân luồng 3 mức duyệt (UC-17B)
        TriageLevel triageLevel = routeTriageLevel(
                piiSafe,
                metaComplete,
                noConflict,
                structClear,
                isNewDocument,
                impactLevel,
                request.securityLevel()
        );

        String reasonSummary = buildReasonSummary(triageLevel, piiSafe, noConflict, impactLevel, request.securityLevel(), isNewDocument);
        String scorecardJson = serializeScorecard(triageLevel, impactLevel, passedCount, criteria, reasonSummary);

        return new AutoTriageResult(
                triageLevel,
                impactLevel,
                passedCount,
                criteria.size(),
                criteria,
                reasonSummary,
                scorecardJson
        );
    }

    private static TriageLevel routeTriageLevel(
            boolean piiSafe,
            boolean metaComplete,
            boolean noConflict,
            boolean structClear,
            boolean isNewDocument,
            ImpactLevel impactLevel,
            SecurityLevel securityLevel
    ) {
        // Luồng Đỏ — STRICT_REVIEW
        if (!noConflict
                || !piiSafe
                || securityLevel == SecurityLevel.RESTRICTED
                || (!isNewDocument && impactLevel == ImpactLevel.MAJOR)) {
            return TriageLevel.STRICT_REVIEW;
        }

        // Luồng Xanh — AUTO_APPROVE (đạt 5/5 tiêu chí + PUBLIC_ORG/DEPARTMENT + cập nhật MINOR)
        boolean allowedSecurity = securityLevel == SecurityLevel.PUBLIC_ORG || securityLevel == SecurityLevel.DEPARTMENT;
        if (!isNewDocument
                && impactLevel == ImpactLevel.MINOR
                && metaComplete
                && structClear
                && allowedSecurity) {
            return TriageLevel.AUTO_APPROVE;
        }

        // Luồng Vàng — QUICK_REVIEW
        return TriageLevel.QUICK_REVIEW;
    }

    private static ImpactLevel assessImpactLevel(String previousContent, String newContent) {
        List<String> prevNumbers = extractNumbers(previousContent);
        List<String> nextNumbers = extractNumbers(newContent);
        if (!prevNumbers.equals(nextNumbers)) {
            return ImpactLevel.MAJOR;
        }

        // Chỉ coi là MAJOR về từ khóa nếu có sự thêm/bớt từ khóa trọng yếu giữa 2 phiên bản
        Map<String, Integer> prevKwCounts = countCriticalKeywords(previousContent);
        Map<String, Integer> nextKwCounts = countCriticalKeywords(newContent);
        if (!prevKwCounts.equals(nextKwCounts)) {
            return ImpactLevel.MAJOR;
        }

        List<String> prevLines = normalizeLines(previousContent);
        List<String> nextLines = normalizeLines(newContent);

        Set<String> prevSet = Set.copyOf(prevLines);
        Set<String> nextSet = Set.copyOf(nextLines);

        int addedCount = 0;
        for (String line : nextLines) {
            if (!prevSet.contains(line)) {
                addedCount++;
            }
        }
        int removedCount = 0;
        for (String line : prevLines) {
            if (!nextSet.contains(line)) {
                removedCount++;
            }
        }

        int effectiveChangedLines = Math.max(addedCount, removedCount);
        int totalLines = Math.max(1, Math.max(prevLines.size(), nextLines.size()));
        if (effectiveChangedLines > 5 || ((double) effectiveChangedLines / totalLines) > 0.50d) {
            return ImpactLevel.MAJOR;
        }

        return ImpactLevel.MINOR;
    }

    private static Map<String, Integer> countCriticalKeywords(String text) {
        String lower = (text == null ? "" : text).toLowerCase(Locale.ROOT);
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String kw : CRITICAL_KEYWORDS) {
            int count = 0;
            int idx = 0;
            while ((idx = lower.indexOf(kw, idx)) >= 0) {
                count++;
                idx += kw.length();
            }
            if (count > 0) {
                counts.put(kw, count);
            }
        }
        return counts;
    }

    private static List<String> extractNumbers(String text) {
        List<String> numbers = new ArrayList<>();
        Matcher matcher = NUMBER_TOKEN_PATTERN.matcher(text == null ? "" : text);
        while (matcher.find()) {
            numbers.add(matcher.group());
        }
        return numbers;
    }

    private static List<String> normalizeLines(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return Arrays.stream(text.replace("\r\n", "\n").split("\n"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    private static boolean isStructureClear(String content) {
        if (content == null || content.trim().length() < 30) {
            return false;
        }
        return HEADING_OR_LIST_PATTERN.matcher(content).find()
                || normalizeLines(content).size() >= 2;
    }

    private static String buildReasonSummary(
            TriageLevel level,
            boolean piiSafe,
            boolean noConflict,
            ImpactLevel impact,
            SecurityLevel security,
            boolean isNewDocument
    ) {
        if (level == TriageLevel.AUTO_APPROVE) {
            return "Đạt 5/5 tiêu chí và là cập nhật nhỏ (MINOR) trên tài liệu nội bộ an toàn — đủ điều kiện tự động xuất bản.";
        }
        if (level == TriageLevel.STRICT_REVIEW) {
            List<String> reasons = new ArrayList<>();
            if (!noConflict) reasons.add("có mâu thuẫn nội dung");
            if (!piiSafe) reasons.add("phát hiện PII/bảng lương");
            if (security == SecurityLevel.RESTRICTED) reasons.add("mức bảo mật RESTRICTED");
            if (!isNewDocument && impact == ImpactLevel.MAJOR) reasons.add("thay đổi con số/điều khoản trọng yếu (MAJOR)");
            return "Yêu cầu duyệt chặt (STRICT_REVIEW) do: " + String.join(", ", reasons) + ".";
        }
        return isNewDocument
                ? "Tài liệu mới an toàn, không mâu thuẫn — chuyển luồng duyệt nhanh (QUICK_REVIEW)."
                : "Cập nhật nhỏ cần bổ sung kiểm tra nhanh (QUICK_REVIEW).";
    }

    private String serializeScorecard(
            TriageLevel triageLevel,
            ImpactLevel impactLevel,
            int passedCount,
            List<ScorecardCriterionResult> criteria,
            String reasonSummary
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("triageLevel", triageLevel.name());
        payload.put("impactLevel", impactLevel.name());
        payload.put("passedCount", passedCount);
        payload.put("totalCriteria", criteria.size());
        payload.put("reasonSummary", reasonSummary);
        payload.put("criteria", criteria);
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }
}
