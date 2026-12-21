package com.pulsewiki.quality.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.quality.dto.request.AutoTriageRequest;
import com.pulsewiki.quality.dto.response.AutoTriageResult;
import com.pulsewiki.quality.model.enums.ImpactLevel;
import com.pulsewiki.quality.model.enums.TriageCriterionCode;
import com.pulsewiki.quality.model.enums.TriageLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test cho {@link AutoTriageService} (KAN-41, UC-17B, AT-14):
 * xác minh khung chấm điểm 5 tiêu chí ({@code PII_SAFE}, {@code META_COMPLETE}, {@code NO_CONFLICT},
 * {@code IMPACT_LEVEL}, {@code STRUCT_CLEAR}) và phân luồng 3 mức duyệt
 * ({@code AUTO_APPROVE}, {@code QUICK_REVIEW}, {@code STRICT_REVIEW}).
 */
class AutoTriageServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private AutoTriageService service;

    @BeforeEach
    void setUp() {
        service = new AutoTriageService(new PiiScannerService(), objectMapper);
    }

    @Test
    void evaluate_shouldReturnAutoApproveForMinorTypoFixPassingAllFiveCriteria() throws Exception {
        String prev = "# Quy trình Hoàn ứng\n\n- Nhân viên nộp chứng từ trong vòng 07 ngày làm việc.\n- Hạn mức khách sạn tối đa 1.500.000 VNĐ.";
        String next = "# Quy trình Hoàn ứng\n\n- Nhân viên nộp chứng từ trong vòng 07 ngày làm việc.\n- Hạn mức khách sạn tối đa 1.500.000 VNĐ (đã kiểm tra chính tả).";

        AutoTriageResult result = service.evaluate(new AutoTriageRequest(
                "Quy trình Hoàn ứng",
                DocType.SOP,
                UUID.randomUUID(),
                SecurityLevel.PUBLIC_ORG,
                LocalDate.of(2026, 12, 1),
                next,
                prev,
                false,
                PiiPolicy.MASK_BEFORE_AI
        ));

        assertThat(result.triageLevel()).isEqualTo(TriageLevel.AUTO_APPROVE);
        assertThat(result.impactLevel()).isEqualTo(ImpactLevel.MINOR);
        assertThat(result.passedCount()).isEqualTo(5);
        assertThat(result.totalCriteria()).isEqualTo(5);

        JsonNode json = objectMapper.readTree(result.qualityScorecardJson());
        assertThat(json.path("triageLevel").asText()).isEqualTo("AUTO_APPROVE");
        assertThat(json.path("passedCount").asInt()).isEqualTo(5);
    }

    @Test
    void evaluate_shouldReturnStrictReviewWhenFinancialLimitChanges() {
        String prev = "# Quy trình Hoàn ứng\n\n- Hạn mức lưu trú tối đa 1.200.000 VNĐ/đêm.";
        String next = "# Quy trình Hoàn ứng\n\n- Hạn mức lưu trú tối đa 1.500.000 VNĐ/đêm.";

        AutoTriageResult result = service.evaluate(new AutoTriageRequest(
                "Quy trình Hoàn ứng",
                DocType.SOP,
                UUID.randomUUID(),
                SecurityLevel.PUBLIC_ORG,
                LocalDate.of(2026, 12, 1),
                next,
                prev,
                false,
                PiiPolicy.MASK_BEFORE_AI
        ));

        assertThat(result.triageLevel()).isEqualTo(TriageLevel.STRICT_REVIEW);
        assertThat(result.impactLevel()).isEqualTo(ImpactLevel.MAJOR);
    }

    @Test
    void evaluate_shouldReturnStrictReviewWhenConflictDetectedOrPiiOrRestricted() {
        String cleanContent = "# Nội quy\n\n- Giờ làm việc từ 08:30 đến 17:30.";

        // 1. Có mâu thuẫn
        AutoTriageResult conflictRes = service.evaluate(new AutoTriageRequest(
                "Nội quy", DocType.POLICY, UUID.randomUUID(), SecurityLevel.PUBLIC_ORG,
                LocalDate.now(), cleanContent, cleanContent, true, PiiPolicy.MASK_BEFORE_AI
        ));
        assertThat(conflictRes.triageLevel()).isEqualTo(TriageLevel.STRICT_REVIEW);
        assertThat(conflictRes.criteria())
                .anyMatch(c -> c.code() == TriageCriterionCode.NO_CONFLICT && !c.passed());

        // 2. Tài liệu RESTRICTED
        AutoTriageResult restrictedRes = service.evaluate(new AutoTriageRequest(
                "Hợp đồng mật", DocType.CONTRACT, UUID.randomUUID(), SecurityLevel.RESTRICTED,
                LocalDate.now(), cleanContent, cleanContent, false, PiiPolicy.MASK_BEFORE_AI
        ));
        assertThat(restrictedRes.triageLevel()).isEqualTo(TriageLevel.STRICT_REVIEW);

        // 3. Phát hiện PII
        AutoTriageResult piiRes = service.evaluate(new AutoTriageRequest(
                "Danh sách liên hệ", DocType.OTHER, UUID.randomUUID(), SecurityLevel.DEPARTMENT,
                LocalDate.now(), "# Liên hệ\n\n- CCCD: 079099001234", null, false, PiiPolicy.MASK_BEFORE_AI
        ));
        assertThat(piiRes.triageLevel()).isEqualTo(TriageLevel.STRICT_REVIEW);
        assertThat(piiRes.criteria())
                .anyMatch(c -> c.code() == TriageCriterionCode.PII_SAFE && !c.passed());
    }

    @Test
    void evaluate_shouldReturnQuickReviewForNewCleanDocumentOrMinorMissingEffectiveDate() {
        String cleanDoc = "# Hướng dẫn Onboarding\n\n- Bước 1: Nhận tài khoản email.\n- Bước 2: Đọc nội quy công ty.";

        // Tài liệu mới sạch PII, không mâu thuẫn, PUBLIC_ORG -> QUICK_REVIEW
        AutoTriageResult newDocRes = service.evaluate(new AutoTriageRequest(
                "Hướng dẫn Onboarding", DocType.SOP, UUID.randomUUID(), SecurityLevel.PUBLIC_ORG,
                LocalDate.now(), cleanDoc, null, false, PiiPolicy.MASK_BEFORE_AI
        ));
        assertThat(newDocRes.triageLevel()).isEqualTo(TriageLevel.QUICK_REVIEW);

        // Cập nhật nhỏ nhưng thiếu effectiveDate -> META_COMPLETE = false -> không đạt 5/5 -> QUICK_REVIEW
        AutoTriageResult missingMetaRes = service.evaluate(new AutoTriageRequest(
                "Hướng dẫn Onboarding", DocType.SOP, UUID.randomUUID(), SecurityLevel.PUBLIC_ORG,
                null, cleanDoc + " (bổ sung)", cleanDoc, false, PiiPolicy.MASK_BEFORE_AI
        ));
        assertThat(missingMetaRes.triageLevel()).isEqualTo(TriageLevel.QUICK_REVIEW);
        assertThat(missingMetaRes.passedCount()).isEqualTo(4);
        assertThat(missingMetaRes.criteria())
                .anyMatch(c -> c.code() == TriageCriterionCode.META_COMPLETE && !c.passed());
    }
}
