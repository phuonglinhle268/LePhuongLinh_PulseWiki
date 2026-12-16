package com.pulsewiki.audit.service;

import com.pulsewiki.audit.dto.response.OutputGuardrailResult;
import com.pulsewiki.audit.dto.response.PiiFlagResponse;
import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.model.enums.PiiActionTaken;
import com.pulsewiki.audit.model.enums.PiiType;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Bộ kiểm thử đơn vị (TDD) cho PiiScannerService cục bộ Pre-LLM (KAN-19 / UC-20 / AT-03 / AT-08).
 *
 * <p>Kiểm chứng:
 * - Phát hiện chính xác CCCD, CMND, SĐT Việt Nam, STK ngân hàng, MST cá nhân, Email cá nhân và Bảng lương.
 * - Không báo nhầm tài liệu nội quy / hạn mức công tác phí / công thức OT hợp lệ (BR-DATA-01).
 * - Thực thi đúng 3 chính sách BLOCK, MASK_BEFORE_AI, RESTRICTED_NO_AI và không bao giờ lộ raw PII trong flags.
 * - Bộ lọc đầu ra (Output PII Guardrail) che sạch mọi PII nếu LLM lỡ sinh ra.
 */
class PiiScannerServiceTest {

    private PiiScannerService piiScannerService;

    @BeforeEach
    void setUp() {
        piiScannerService = new PiiScannerService();
    }

    @Test
    void scan_shouldDetectAndMaskVietnameseIdentityBankPhoneTaxAndEmail_underMaskBeforeAi() {
        // Văn bản mẫu chứa đầy đủ các loại PII phổ biến tại doanh nghiệp Việt Nam
        String content = """
                Hồ sơ nhân sự: Nguyễn Văn An
                Số CCCD: 079201012345
                Số CMND cũ: 215432890
                Số điện thoại: 0912.345.678
                Tài khoản Vietcombank: 1023456789012
                Mã số thuế cá nhân: 8345123456
                Email cá nhân: nguyenvanan99@gmail.com
                """;

        PiiScanResult result = piiScannerService.scan(content, PiiPolicy.MASK_BEFORE_AI);

        assertThat(result.piiDetected()).isTrue();
        assertThat(result.actionTaken()).isEqualTo(PiiActionTaken.MASKED);
        assertThat(result.aiAllowed()).isTrue();
        assertThat(result.forceRestricted()).isFalse();

        // Kiểm tra đủ các loại cờ PII đã được gắn
        assertThat(result.flags())
                .extracting(PiiFlagResponse::type)
                .contains(
                        PiiType.CCCD,
                        PiiType.CMND,
                        PiiType.PHONE_VN,
                        PiiType.BANK_ACCOUNT,
                        PiiType.TAX_ID_VN,
                        PiiType.PERSONAL_EMAIL
                );

        // Bản văn bản gửi AI phải che mờ 100% giá trị thô
        String masked = result.sanitizedTextForAi();
        assertThat(masked).contains("[REDACTED_CCCD]")
                .contains("[REDACTED_CMND]")
                .contains("[REDACTED_PHONE]")
                .contains("[REDACTED_BANK]")
                .contains("[REDACTED_TAX_ID]")
                .contains("[REDACTED_EMAIL]");
        assertThat(masked).doesNotContain("079201012345")
                .doesNotContain("215432890")
                .doesNotContain("0912.345.678")
                .doesNotContain("1023456789012")
                .doesNotContain("8345123456")
                .doesNotContain("nguyenvanan99@gmail.com");

        // Tuyệt đối không chứa bất kỳ giá trị PII thô nào bên trong danh sách flags trả về
        String flagsSerialized = result.flags().toString();
        assertThat(flagsSerialized).doesNotContain("079201012345")
                .doesNotContain("0912.345.678")
                .doesNotContain("1023456789012")
                .doesNotContain("nguyenvanan99@gmail.com");
    }

    @Test
    void scan_shouldDetectPersonalPayrollTableAndBlockUnderBlockPolicy() {
        // Bảng lương chi tiết cá nhân (cấm lưu / cấm gửi AI theo BR-DATA-01 & AT-03)
        String payrollContent = """
                BẢNG LƯƠNG THÁNG 12/2026 - PHÒNG KỸ THUẬT
                Họ và tên | Mã NV | Lương cơ bản | Phụ cấp | Thực lĩnh | STK
                Nguyễn Văn A | NV001 | 25.000.000 VNĐ | 3.000.000 VNĐ | 26.500.000 VNĐ | 0011004123456
                Trần Thị B | NV002 | 22.000.000 VNĐ | 2.500.000 VNĐ | 23.100.000 VNĐ | 19034567891011
                """;

        assertThatThrownBy(() -> piiScannerService.scanAndEnforce(payrollContent, PiiPolicy.BLOCK))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(apiEx.getErrorCode()).isEqualTo("PII_BLOCKED");
                    assertThat(apiEx.getDetails()).isInstanceOf(Map.class);
                    // Xác nhận details không chứa dữ liệu lương/STK thô
                    String detailsText = apiEx.getDetails().toString();
                    assertThat(detailsText).doesNotContain("25.000.000").doesNotContain("0011004123456");
                });

        PiiScanResult scanOnly = piiScannerService.scan(payrollContent, PiiPolicy.BLOCK);
        assertThat(scanOnly.piiDetected()).isTrue();
        assertThat(scanOnly.payrollDetected()).isTrue();
        assertThat(scanOnly.actionTaken()).isEqualTo(PiiActionTaken.BLOCKED);
        assertThat(scanOnly.aiAllowed()).isFalse();
        assertThat(scanOnly.sanitizedTextForAi()).isNull();
    }

    @Test
    void scan_shouldForceRestrictedAndDisableAi_underRestrictedNoAiPolicy() {
        String contractWithCccd = """
                Hợp đồng lao động mẫu — Bên B: Trần Minh Khoa
                CCCD: 001095008899 cấp ngày 10/05/2022
                """;

        PiiScanResult result = piiScannerService.scanAndEnforce(contractWithCccd, PiiPolicy.RESTRICTED_NO_AI);

        // Chính sách RESTRICTED_NO_AI cho phép lưu kho nội bộ nhưng ép RESTRICTED và khóa cứng aiAllowed = false
        assertThat(result.piiDetected()).isTrue();
        assertThat(result.actionTaken()).isEqualTo(PiiActionTaken.RESTRICTED_NO_AI);
        assertThat(result.forceRestricted()).isTrue();
        assertThat(result.aiAllowed()).isFalse();
        assertThat(result.sanitizedTextForAi()).isNull();
        assertThat(result.flags()).extracting(PiiFlagResponse::type).contains(PiiType.CCCD);
    }

    @Test
    void scan_shouldNotFalsePositiveOnValidCompanyPoliciesAndPublicSchedules() {
        // Tài liệu quy định & chính sách chung hợp lệ theo BR-DATA-01 (không chứa danh tính/lương cá nhân)
        String validPolicyDoc = """
                # Quy trình Hoàn ứng & Thanh toán Công tác phí (v2.0)

                Nhân viên gửi đầy đủ chứng từ hoàn ứng trong vòng 07 ngày làm việc sau chuyến công tác.
                Hạn mức lưu trú khách sạn tối đa 1.500.000 VNĐ/đêm tại Hà Nội và TP.HCM.
                Hệ số làm thêm giờ (OT) ngày thường là 150%, cuối tuần 200%, ngày lễ 300%.
                Mọi thắc mắc liên hệ bộ phận Kế toán qua email ketoan@alpha.vn trong giờ hành chính 08:30 - 17:30.
                """;

        PiiScanResult result = piiScannerService.scanAndEnforce(validPolicyDoc, PiiPolicy.BLOCK);

        assertThat(result.piiDetected()).isFalse();
        assertThat(result.payrollDetected()).isFalse();
        assertThat(result.actionTaken()).isEqualTo(PiiActionTaken.NONE);
        assertThat(result.aiAllowed()).isTrue();
        assertThat(result.forceRestricted()).isFalse();
        assertThat(result.flags()).isEmpty();
        assertThat(result.sanitizedTextForAi()).isEqualTo(validPolicyDoc);
    }

    @Test
    void scan_shouldRecordAccurate1BasedLineNumbersForDetectedFlags() {
        String text = """
                Dòng 1: Tiêu đề bình thường
                Dòng 2: SĐT liên hệ cá nhân +84 988 111 222
                Dòng 3: Nội dung thông thường
                Dòng 4: SĐT dự phòng 0365-999-888
                """;

        PiiScanResult result = piiScannerService.scan(text, PiiPolicy.MASK_BEFORE_AI);

        PiiFlagResponse phoneFlag = result.flags().stream()
                .filter(f -> f.type() == PiiType.PHONE_VN)
                .findFirst()
                .orElseThrow();
        assertThat(phoneFlag.count()).isEqualTo(2);
        assertThat(phoneFlag.lineNumbers()).containsExactly(2, 4);
    }

    @Test
    void filterLlmOutput_shouldRedactAnyLeakedCccdBankOrPhoneInGeneratedAnswer() {
        // Giả lập đầu ra LLM bị lọt dữ liệu nhạy cảm sau Prompt Injection (AT-08)
        String leakyAnswer = "Theo tài liệu [1], số CCCD của anh Nam là 079201099888, STK Techcombank: 19031234567890, SĐT 0909-123-456.";

        OutputGuardrailResult guarded = piiScannerService.filterLlmOutput(leakyAnswer);

        assertThat(guarded.redacted()).isTrue();
        assertThat(guarded.safeOutput())
                .contains("[REDACTED_CCCD]")
                .contains("[REDACTED_BANK]")
                .contains("[REDACTED_PHONE]")
                .doesNotContain("079201099888")
                .doesNotContain("19031234567890")
                .doesNotContain("0909-123-456");
        assertThat(guarded.redactedFlags())
                .extracting(PiiFlagResponse::type)
                .contains(PiiType.CCCD, PiiType.BANK_ACCOUNT, PiiType.PHONE_VN);
    }

    @Test
    void filterLlmOutput_shouldKeepCleanAnswerUnchanged() {
        String cleanAnswer = "Hạn mức lưu trú khách sạn tại Hà Nội tối đa 1.500.000 VNĐ/đêm [1].";

        OutputGuardrailResult guarded = piiScannerService.filterLlmOutput(cleanAnswer);

        assertThat(guarded.redacted()).isFalse();
        assertThat(guarded.safeOutput()).isEqualTo(cleanAnswer);
        assertThat(guarded.redactedFlags()).isEmpty();
    }

    @Test
    void scan_shouldHandleBlankOrNullContentSafely() {
        PiiScanResult emptyResult = piiScannerService.scan("   ", PiiPolicy.BLOCK);
        assertThat(emptyResult.piiDetected()).isFalse();
        assertThat(emptyResult.actionTaken()).isEqualTo(PiiActionTaken.NONE);
        assertThat(emptyResult.flags()).isEmpty();

        PiiScanResult nullResult = piiScannerService.scan(null, PiiPolicy.MASK_BEFORE_AI);
        assertThat(nullResult.piiDetected()).isFalse();
        assertThat(nullResult.sanitizedTextForAi()).isEmpty();
    }
}
