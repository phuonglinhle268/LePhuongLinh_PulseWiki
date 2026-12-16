package com.pulsewiki.audit.service;

import com.pulsewiki.audit.dto.response.OutputGuardrailResult;
import com.pulsewiki.audit.dto.response.PiiFlagResponse;
import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.model.enums.PiiActionTaken;
import com.pulsewiki.audit.model.enums.PiiType;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dịch vụ quét và che mờ dữ liệu cá nhân / nhạy cảm (PII) hoàn toàn cục bộ tại Java Backend (KAN-19 / UC-20).
 *
 * <p>Quy tắc bất biến (AGENTS.md Rule 3 & Rule 7):
 * 1. Chạy cục bộ 100% TRƯỚC KHI gọi bất kỳ API AI bên thứ ba nào (Gemini / Cohere).
 * 2. Tuyệt đối KHÔNG ghi giá trị PII thô vào log ứng dụng hay danh sách PiiFlagResponse.
 * 3. Phân biệt rõ bảng lương cá nhân (CẤM) với quy định chung hợp lệ như hạn mức công tác phí hay hệ số OT (BR-DATA-01).
 * 4. Cung cấp lớp lọc đầu ra (Output PII Guardrail) chặn rò rỉ CCCD/STK/SĐT trong câu trả lời của LLM (AT-08).
 */
@Service
public class PiiScannerService {

    // 1. Số tài khoản ngân hàng đi kèm ngữ cảnh STK hoặc tên các ngân hàng phổ biến tại Việt Nam (8–19 chữ số)
    private static final Pattern CONTEXT_BANK_PATTERN = Pattern.compile(
            "(?iu)((?:số\\s*tài\\s*khoản|tài\\s*khoản\\s*ngân\\s*hàng|tk\\s*ngân\\s*hàng|\\bstk\\b|" +
                    "vietcombank|\\bvcb\\b|techcombank|\\btcb\\b|bidv|vietinbank|mbbank|\\bmb\\s*bank\\b|" +
                    "\\bacb\\b|vpbank|sacombank|tpbank|agribank|hdbank|\\bvib\\b|\\bshb\\b|\\bmsb\\b|" +
                    "\\bocb\\b|eximbank|seabank)[^\\r\\n\\d]{0,25})(\\d(?:[\\s.-]?\\d){7,18})(?!\\d)"
    );

    // 2. Mã số thuế cá nhân đi kèm ngữ cảnh MST / mã số thuế (10 chữ số, tùy chọn hậu tố -3 chữ số)
    private static final Pattern CONTEXT_TAX_ID_PATTERN = Pattern.compile(
            "(?iu)((?:mã\\s*số\\s*thuế|\\bmst\\b)[^\\r\\n\\d]{0,25})(\\d{10}(?:-\\d{3})?)(?!\\d)"
    );

    // 3. CCCD 12 chữ số có ngữ cảnh rõ ràng (CCCD / căn cước / số định danh)
    private static final Pattern CONTEXT_CCCD_PATTERN = Pattern.compile(
            "(?iu)((?:\\bcccd\\b|căn\\s*cước(?:\\s*công\\s*dân)?|số\\s*định\\s*danh)[^\\r\\n\\d]{0,25})(\\d(?:[\\s.-]?\\d){11})(?!\\d)"
    );

    // 4. CCCD 12 chữ số đứng độc lập bắt đầu bằng mã tỉnh Việt Nam (001..096) — chống lọt khi không ghi chữ "CCCD"
    private static final Pattern STANDALONE_CCCD_PATTERN = Pattern.compile(
            "(?<!\\d)(0(?:0[1-9]|[1-8]\\d|9[0-6])\\d{9})(?!\\d)"
    );

    // 5. CMND cũ 9 chữ số đi kèm ngữ cảnh CMND / chứng minh nhân dân / chứng minh thư
    private static final Pattern CONTEXT_CMND_PATTERN = Pattern.compile(
            "(?iu)((?:\\bcmnd\\b|chứng\\s*minh\\s*(?:nhân\\s*dân|thư))[^\\r\\n\\d]{0,25})(\\d(?:[\\s.-]?\\d){8})(?!\\d)"
    );

    // 6. Số điện thoại di động Việt Nam (đầu 0 hoặc +84/84 kèm dấu cách/gạch tùy chọn + nhà mạng 3|5|7|8|9 + 8 chữ số)
    private static final Pattern PHONE_VN_PATTERN = Pattern.compile(
            "(?<![\\d+])((?:(?:\\+84|84)[.\\s-]?|0)(?:3|5|7|8|9)\\d(?:[.\\s-]?\\d){7})(?!\\d)"
    );

    // 7. Email cá nhân phổ biến (Gmail, Yahoo, Outlook, Hotmail, iCloud...) hoặc email gắn ngữ cảnh cá nhân
    private static final Pattern PERSONAL_PROVIDER_EMAIL_PATTERN = Pattern.compile(
            "(?i)\\b([A-Za-z0-9._%+-]+@(?:gmail\\.com|yahoo\\.com(?:\\.vn)?|outlook\\.com|hotmail\\.com|icloud\\.com|live\\.com))\\b"
    );
    private static final Pattern CONTEXT_EMAIL_PATTERN = Pattern.compile(
            "(?iu)((?:email\\s*cá\\s*nhân|email\\s*nhân\\s*viên|email\\s*khách\\s*hàng)[^\\r\\n@]{0,20})([A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,})"
    );

    // 8. Bộ dấu hiệu nhận diện bảng lương / phiếu lương cá nhân (BR-DATA-01 & AT-03)
    private static final Pattern PAYROLL_HEADER_PATTERN = Pattern.compile(
            "(?iu)(bảng\\s*lương|phiếu\\s*lương|payslip|danh\\s*sách\\s*lương|bảng\\s*thanh\\s*toán\\s*tiền\\s*lương)"
    );
    private static final Pattern PAYROLL_PERSON_COLUMN_PATTERN = Pattern.compile(
            "(?iu)(họ\\s*(?:và\\s*)?tên|mã\\s*nv|mã\\s*nhân\\s*viên|nhân\\s*viên)"
    );
    private static final Pattern PAYROLL_COMPENSATION_COLUMN_PATTERN = Pattern.compile(
            "(?iu)(lương\\s*cơ\\s*bản|thực\\s*lĩnh|lương\\s*net|lương\\s*gross|tổng\\s*thu\\s*nhập|thu\\s*nhập\\s*thực\\s*nhận|phụ\\s*cấp)"
    );
    // Dòng nêu trực tiếp lương cá nhân kèm số tiền cụ thể (VD: "Lương cơ bản: 25.000.000 VNĐ" hoặc "Thực lĩnh 18tr")
    private static final Pattern LINE_PERSONAL_SALARY_PATTERN = Pattern.compile(
            "(?iu)((?:lương\\s*cơ\\s*bản|thực\\s*lĩnh|lương\\s*net|lương\\s*gross|mức\\s*lương\\s*cá\\s*nhân|thu\\s*nhập\\s*thực\\s*nhận)[^\\r\\n\\d]{0,25})(\\d{1,3}(?:[.,]\\d{3})+(?:\\s*(?:vnđ|vnd|đ))?|\\d+(?:[.,]\\d+)?\\s*(?:triệu|tr)\\b)"
    );
    // Số tiền lớn xuất hiện trên dòng dữ liệu của bảng lương (VD: 25.000.000 VNĐ)
    private static final Pattern PAYROLL_ROW_MONEY_PATTERN = Pattern.compile(
            "(?iu)(\\d{1,3}(?:[.,]\\d{3}){2,}(?:\\s*(?:vnđ|vnd|đ))?)"
    );
    // Chuỗi 9–19 chữ số (số tài khoản ngân hàng) nằm trong cột bảng lương không có chữ "STK" lặp lại trên từng dòng
    private static final Pattern PAYROLL_ROW_ACCOUNT_PATTERN = Pattern.compile(
            "(?<!\\d)(\\d{9,19})(?!\\d)"
    );

    /**
     * Quét PII cục bộ trên văn bản và tính toán hành động tương ứng với chính sách công ty.
     * Hàm này KHÔNG ném exception khi gặp chính sách BLOCK (dùng cho chế độ xem trước / phân tích IDP).
     *
     * @param content văn bản thô cần kiểm tra
     * @param policy chính sách xử lý PII của công ty (nếu null mặc định dùng MASK_BEFORE_AI)
     * @return kết quả quét gồm danh sách cờ an toàn và bản văn bản đã che mờ (nếu được phép gửi AI)
     */
    public PiiScanResult scan(String content, PiiPolicy policy) {
        PiiPolicy effectivePolicy = policy == null ? PiiPolicy.MASK_BEFORE_AI : policy;
        if (content == null || content.isBlank()) {
            return new PiiScanResult(
                    false,
                    false,
                    effectivePolicy,
                    PiiActionTaken.NONE,
                    true,
                    false,
                    List.of(),
                    content == null ? "" : content
            );
        }

        ScanContext ctx = executeLocalScan(content);
        if (!ctx.hasAnyPii()) {
            return new PiiScanResult(
                    false,
                    false,
                    effectivePolicy,
                    PiiActionTaken.NONE,
                    true,
                    false,
                    List.of(),
                    content
            );
        }

        List<PiiFlagResponse> flags = ctx.toFlagResponses();

        // Áp dụng đúng 3 chế độ bảo vệ PII theo đặc tả UC-04 & UC-20
        return switch (effectivePolicy) {
            case BLOCK -> new PiiScanResult(
                    true,
                    ctx.payrollDetected,
                    effectivePolicy,
                    PiiActionTaken.BLOCKED,
                    false,
                    true,
                    flags,
                    null
            );
            case RESTRICTED_NO_AI -> new PiiScanResult(
                    true,
                    ctx.payrollDetected,
                    effectivePolicy,
                    PiiActionTaken.RESTRICTED_NO_AI,
                    false,
                    true,
                    flags,
                    null
            );
            case MASK_BEFORE_AI -> new PiiScanResult(
                    true,
                    ctx.payrollDetected,
                    effectivePolicy,
                    PiiActionTaken.MASKED,
                    true,
                    false,
                    flags,
                    ctx.maskedText
            );
        };
    }

    /**
     * Quét PII cục bộ và thực thi cưỡng chế chính sách công ty.
     * Nếu chính sách là BLOCK và phát hiện PII/bảng lương -> ném ngay HTTP 422 PII_BLOCKED (chỉ kèm cờ an toàn, 0 raw PII).
     *
     * @param content văn bản thô cần kiểm tra
     * @param policy chính sách PII hiện hành của công ty
     * @return kết quả quét (khi không bị chặn)
     */
    public PiiScanResult scanAndEnforce(String content, PiiPolicy policy) {
        PiiScanResult result = scan(content, policy);
        if (result.actionTaken() == PiiActionTaken.BLOCKED) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "PII_BLOCKED",
                    "Nội dung chứa thông tin cá nhân hoặc bảng lương nhạy cảm, bị chặn theo chính sách bảo mật của công ty.",
                    Map.of(
                            "payrollDetected", result.payrollDetected(),
                            "piiFlags", result.flags()
                    )
            );
        }
        return result;
    }

    /**
     * Bộ lọc PII đầu ra cho câu trả lời LLM (Output PII Guardrail — BR-CONS-05 / NFR-AI-01 / AT-08).
     * Tự động che mờ bất kỳ chuỗi CCCD, CMND, SĐT, STK, MST, email cá nhân hoặc lương cá nhân nào lỡ xuất hiện.
     *
     * @param llmOutput câu trả lời thô nhận từ mô hình ngôn ngữ
     * @return câu trả lời đã được làm sạch an toàn kèm cờ các loại dữ liệu đã che
     */
    public OutputGuardrailResult filterLlmOutput(String llmOutput) {
        if (llmOutput == null || llmOutput.isBlank()) {
            return new OutputGuardrailResult(false, llmOutput == null ? "" : llmOutput, List.of());
        }
        ScanContext ctx = executeLocalScan(llmOutput);
        if (!ctx.hasAnyPii()) {
            return new OutputGuardrailResult(false, llmOutput, List.of());
        }
        return new OutputGuardrailResult(true, ctx.maskedText, ctx.toFlagResponses());
    }

    /**
     * Chạy toàn bộ bộ luật Regex Việt Nam & nhận diện cấu trúc bảng lương theo từng dòng (1-based).
     * Thứ tự ưu tiên che mờ được sắp xếp để tránh đè khớp (VD: STK ngân hàng trước CCCD độc lập).
     */
    private ScanContext executeLocalScan(String content) {
        boolean isPayrollDoc = isPayrollDocument(content);
        String[] lines = content.split("\\r?\\n", -1);
        StringBuilder maskedBuilder = new StringBuilder(content.length());
        ScanContext ctx = new ScanContext(isPayrollDoc);

        for (int i = 0; i < lines.length; i++) {
            int lineNumber = i + 1;
            String line = lines[i];
            String sanitizedLine = line;

            // 1. Số tài khoản ngân hàng có ngữ cảnh STK / tên ngân hàng VN
            sanitizedLine = maskGroupTwo(sanitizedLine, CONTEXT_BANK_PATTERN, PiiType.BANK_ACCOUNT, lineNumber, ctx);

            // 2. Mã số thuế cá nhân có ngữ cảnh MST
            sanitizedLine = maskGroupTwo(sanitizedLine, CONTEXT_TAX_ID_PATTERN, PiiType.TAX_ID_VN, lineNumber, ctx);

            // 3. CCCD 12 chữ số có ngữ cảnh rõ ràng
            sanitizedLine = maskGroupTwo(sanitizedLine, CONTEXT_CCCD_PATTERN, PiiType.CCCD, lineNumber, ctx);

            // 4. CCCD 12 chữ số đứng độc lập khớp mã tỉnh VN (chặn trường hợp bỏ chữ "CCCD")
            sanitizedLine = maskGroupOne(sanitizedLine, STANDALONE_CCCD_PATTERN, PiiType.CCCD, lineNumber, ctx);

            // 5. CMND cũ 9 chữ số có ngữ cảnh
            sanitizedLine = maskGroupTwo(sanitizedLine, CONTEXT_CMND_PATTERN, PiiType.CMND, lineNumber, ctx);

            // 6. Số điện thoại di động Việt Nam
            sanitizedLine = maskGroupOne(sanitizedLine, PHONE_VN_PATTERN, PiiType.PHONE_VN, lineNumber, ctx);

            // 7. Email cá nhân (Gmail/Yahoo/Outlook...) và email gắn ngữ cảnh cá nhân
            sanitizedLine = maskGroupOne(sanitizedLine, PERSONAL_PROVIDER_EMAIL_PATTERN, PiiType.PERSONAL_EMAIL, lineNumber, ctx);
            sanitizedLine = maskGroupTwo(sanitizedLine, CONTEXT_EMAIL_PATTERN, PiiType.PERSONAL_EMAIL, lineNumber, ctx);

            // 8. Dòng chứa mức lương cá nhân cụ thể (VD: "Lương cơ bản: 25.000.000 VNĐ")
            sanitizedLine = maskGroupTwo(sanitizedLine, LINE_PERSONAL_SALARY_PATTERN, PiiType.PERSONAL_SALARY, lineNumber, ctx);

            // 9. Nếu cả tài liệu là bảng lương / phiếu lương cá nhân -> che thêm số tiền & số tài khoản trên từng dòng dữ liệu
            if (isPayrollDoc) {
                boolean hasMoneyOnRow = PAYROLL_ROW_MONEY_PATTERN.matcher(sanitizedLine).find();
                if (hasMoneyOnRow) {
                    sanitizedLine = maskGroupOne(sanitizedLine, PAYROLL_ROW_MONEY_PATTERN, PiiType.PERSONAL_SALARY, lineNumber, ctx);
                    sanitizedLine = maskGroupOne(sanitizedLine, PAYROLL_ROW_ACCOUNT_PATTERN, PiiType.BANK_ACCOUNT, lineNumber, ctx);
                } else if (PAYROLL_HEADER_PATTERN.matcher(line).find()) {
                    // Ghi nhận vị trí tiêu đề bảng lương trong danh sách cờ
                    ctx.record(PiiType.PERSONAL_SALARY, lineNumber);
                }
            }

            maskedBuilder.append(sanitizedLine);
            if (i < lines.length - 1) {
                maskedBuilder.append('\n');
            }
        }

        ctx.maskedText = maskedBuilder.toString();
        return ctx;
    }

    /**
     * Nhận diện tài liệu có cấu trúc bảng lương / phiếu lương cá nhân.
     * Tránh báo nhầm các quy định chung (VD: hạn mức lưu trú khách sạn, công thức OT) bằng cách yêu cầu
     * kết hợp tiêu đề bảng lương hoặc cặp cột (danh tính cá nhân + khoản thu nhập cá nhân).
     */
    private boolean isPayrollDocument(String content) {
        String lower = content.toLowerCase(Locale.ROOT);
        boolean hasPayrollHeader = PAYROLL_HEADER_PATTERN.matcher(lower).find();
        boolean hasPersonSignal = PAYROLL_PERSON_COLUMN_PATTERN.matcher(lower).find();
        boolean hasCompSignal = PAYROLL_COMPENSATION_COLUMN_PATTERN.matcher(lower).find();

        // Bảng lương chuẩn: có tiêu đề bảng/phiếu lương kèm cột thu nhập, HOẶC kết hợp cột danh tính + cột lương/thực lĩnh
        return (hasPayrollHeader && (hasCompSignal || hasPersonSignal))
                || (hasPersonSignal && hasCompSignal && PAYROLL_ROW_MONEY_PATTERN.matcher(content).find());
    }

    /** Thay thế toàn bộ chuỗi khớp ở group(1) bằng nhãn che mờ và cộng dồn bộ đếm cờ PII. */
    private String maskGroupOne(String line, Pattern pattern, PiiType type, int lineNumber, ScanContext ctx) {
        Matcher matcher = pattern.matcher(line);
        if (!matcher.find()) {
            return line;
        }
        StringBuilder sb = new StringBuilder();
        do {
            ctx.record(type, lineNumber);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(type.getRedactionToken()));
        } while (matcher.find());
        matcher.appendTail(sb);
        return sb.toString();
    }

    /** Giữ lại tiền tố ngữ cảnh ở group(1) và chỉ che mờ giá trị nhạy cảm ở group(2). */
    private String maskGroupTwo(String line, Pattern pattern, PiiType type, int lineNumber, ScanContext ctx) {
        Matcher matcher = pattern.matcher(line);
        if (!matcher.find()) {
            return line;
        }
        StringBuilder sb = new StringBuilder();
        do {
            ctx.record(type, lineNumber);
            String replacement = matcher.group(1) + type.getRedactionToken();
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        } while (matcher.find());
        matcher.appendTail(sb);
        return sb.toString();
    }

    /** Trạng thái nội bộ gom nhóm số lần xuất hiện và số dòng (1-based) theo từng loại PII. */
    private static final class ScanContext {
        private final boolean payrollDetected;
        private final Map<PiiType, Integer> counts = new EnumMap<>(PiiType.class);
        private final Map<PiiType, Set<Integer>> lineNumbers = new EnumMap<>(PiiType.class);
        private String maskedText = "";

        private ScanContext(boolean payrollDetected) {
            this.payrollDetected = payrollDetected;
        }

        private void record(PiiType type, int lineNumber) {
            counts.merge(type, 1, Integer::sum);
            lineNumbers.computeIfAbsent(type, k -> new LinkedHashSet<>()).add(lineNumber);
        }

        private boolean hasAnyPii() {
            return !counts.isEmpty();
        }

        private List<PiiFlagResponse> toFlagResponses() {
            List<PiiFlagResponse> responses = new ArrayList<>();
            for (Map.Entry<PiiType, Integer> entry : counts.entrySet()) {
                PiiType type = entry.getKey();
                responses.add(new PiiFlagResponse(
                        type,
                        entry.getValue(),
                        List.copyOf(lineNumbers.getOrDefault(type, Set.of())),
                        type.getDescription()
                ));
            }
            return responses;
        }
    }
}
