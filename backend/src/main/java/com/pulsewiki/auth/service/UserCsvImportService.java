package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.response.CsvImportResponse;
import com.pulsewiki.auth.dto.response.CsvImportRowResult;
import com.pulsewiki.auth.model.entity.DepartmentEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Dịch vụ Import danh sách nhân sự từ tệp CSV (UC-03 / KAN-167).
 *
 * <p>Kiểm tra hạn mức thành viên ({@link OrgQuotaService}), validate từng dòng,
 * trả báo cáo thành công / thất bại theo từng dòng và tuyệt đối không ghi mật khẩu thô hay PII vào log.
 */
@Service
public class UserCsvImportService {

    private static final long MAX_CSV_BYTES = 2L * 1024L * 1024L;
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final String TEMP_PWD_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789!@#";

    private final SecureRandom secureRandom = new SecureRandom();
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final OrgQuotaService orgQuotaService;
    private final PasswordEncoder passwordEncoder;
    private final AuditEventService auditEventService;
    private final JdbcTemplate jdbcTemplate;

    public UserCsvImportService(
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            OrgQuotaService orgQuotaService,
            PasswordEncoder passwordEncoder,
            AuditEventService auditEventService
    ) {
        this(userRepository, departmentRepository, orgQuotaService, passwordEncoder, auditEventService, null);
    }

    @Autowired
    public UserCsvImportService(
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            OrgQuotaService orgQuotaService,
            PasswordEncoder passwordEncoder,
            AuditEventService auditEventService,
            JdbcTemplate jdbcTemplate
    ) {
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.orgQuotaService = orgQuotaService;
        this.passwordEncoder = passwordEncoder;
        this.auditEventService = auditEventService;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Đọc tệp CSV ({@code fullName,email,role,departmentCode/departmentName}) và tạo tài khoản nhân sự hợp lệ.
     */
    @Transactional
    public CsvImportResponse importCsv(
            UserPrincipal principal,
            MultipartFile file,
            String defaultPassword
    ) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_FORBIDDEN", "Không có quyền import nhân sự.");
        }
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Vui lòng chọn tệp CSV để tải lên.");
        }
        if (file.getSize() > MAX_CSV_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "Tệp CSV tối đa 2MB.");
        }

        String rawText;
        try {
            rawText = new String(file.getBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Không thể đọc nội dung tệp CSV.");
        }

        // Loại bỏ UTF-8 BOM nếu tệp xuất từ Excel Windows
        if (rawText.startsWith("\uFEFF")) {
            rawText = rawText.substring(1);
        }

        List<String> lines = rawText.lines()
                .map(String::trim)
                .filter(line -> !line.isEmpty())
                .toList();

        if (lines.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Tệp CSV không có dữ liệu.");
        }

        UUID orgId = principal.orgId();
        List<DepartmentEntity> activeDepts = departmentRepository.findByOrgIdAndDeletedAtIsNullOrderByNameAsc(orgId);
        Map<String, UUID> deptByName = new HashMap<>();
        Map<String, UUID> deptById = new HashMap<>();
        for (DepartmentEntity d : activeDepts) {
            deptByName.put(d.getName().trim().toLowerCase(Locale.ROOT), d.getId());
            deptById.put(d.getId().toString().toLowerCase(Locale.ROOT), d.getId());
        }
        UUID defaultDeptId = deptByName.getOrDefault(
                "chung",
                activeDepts.isEmpty() ? null : activeDepts.get(0).getId()
        );

        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long activeMembers = userRepository.countByOrgIdAndStatus(orgId, UserStatus.ACTIVE);

        int startIdx = isHeaderLine(lines.get(0)) ? 1 : 0;
        if (startIdx >= lines.size()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Tệp CSV chỉ có dòng tiêu đề, chưa có dữ liệu nhân sự.");
        }

        String resolvedDefaultPassword = (defaultPassword != null && defaultPassword.length() >= 8)
                ? defaultPassword
                : null;

        List<CsvImportRowResult> results = new ArrayList<>();
        Set<String> seenEmailsInFile = new HashSet<>();
        int successCount = 0;
        int failedCount = 0;

        for (int i = startIdx; i < lines.size(); i++) {
            int rowNumber = i + 1;
            List<String> cols = parseCsvRow(lines.get(i));
            String fullName = cols.size() > 0 ? cols.get(0).trim().replaceAll("\\s+", " ") : "";
            String email = cols.size() > 1 ? cols.get(1).trim().toLowerCase(Locale.ROOT) : "";
            String roleStr = cols.size() > 2 ? cols.get(2).trim().toUpperCase(Locale.ROOT) : "";
            String deptStr = cols.size() > 3 ? cols.get(3).trim() : "";

            String error = validateRow(
                    fullName,
                    email,
                    roleStr,
                    deptStr,
                    seenEmailsInFile,
                    deptByName,
                    deptById,
                    defaultDeptId
            );
            if (error != null) {
                failedCount++;
                results.add(new CsvImportRowResult(rowNumber, email, false, error));
                continue;
            }

            if (activeMembers >= limits.maxMembers()) {
                failedCount++;
                results.add(new CsvImportRowResult(
                        rowNumber,
                        email,
                        false,
                        "Đã đạt trần số lượng thành viên của gói " + limits.planCode() + " (" + limits.maxMembers() + ")."
                ));
                continue;
            }

            Role role = Role.valueOf(roleStr);
            UUID deptId = resolveDepartmentId(deptStr, deptByName, deptById, defaultDeptId);
            String passwordToEncode = resolvedDefaultPassword != null ? resolvedDefaultPassword : generateTempPassword();

            UserEntity user = new UserEntity();
            user.setOrgId(orgId);
            user.setEmail(email);
            user.setFullName(fullName);
            user.setPasswordHash(passwordEncoder.encode(passwordToEncode));
            user.setRole(role);
            user.setStatus(UserStatus.ACTIVE);
            user.setTokenVersion(1);
            user = userRepository.save(user);
            userRepository.addUserToDepartment(user.getId(), deptId);

            if (jdbcTemplate != null) {
                jdbcTemplate.update(
                        """
                        INSERT INTO notifications (id, org_id, recipient_id, type, title, target_id, is_read)
                        VALUES (gen_random_uuid(), ?, ?, 'WELCOME', 'Chào mừng bạn gia nhập không gian làm việc của công ty', ?, FALSE)
                        """,
                        orgId,
                        user.getId(),
                        user.getId()
                );
            }

            seenEmailsInFile.add(email);
            activeMembers++;
            successCount++;
            results.add(new CsvImportRowResult(rowNumber, email, true, "Tạo tài khoản thành công."));
        }

        auditEventService.record(
                orgId,
                principal.userId(),
                "IMPORT_USERS_CSV",
                "USER",
                null,
                Map.of(
                        "totalRows", results.size(),
                        "successCount", successCount,
                        "failedCount", failedCount
                )
        );

        return new CsvImportResponse(results.size(), successCount, failedCount, results);
    }

    private String validateRow(
            String fullName,
            String email,
            String roleStr,
            String deptStr,
            Set<String> seenEmailsInFile,
            Map<String, UUID> deptByName,
            Map<String, UUID> deptById,
            UUID defaultDeptId
    ) {
        if (fullName.length() < 2 || fullName.length() > 150) {
            return "Họ tên phải từ 2 đến 150 ký tự.";
        }
        if (email.isEmpty() || email.length() > 180 || !EMAIL_PATTERN.matcher(email).matches()) {
            return "Email không đúng định dạng.";
        }
        if (seenEmailsInFile.contains(email) || userRepository.existsByEmailIgnoreCase(email)) {
            return "Email đã tồn tại hoặc bị trùng lặp.";
        }
        Role role;
        try {
            role = Role.valueOf(roleStr);
        } catch (IllegalArgumentException ex) {
            return "Vai trò không hợp lệ (chấp nhận COMPANY_ADMIN, DOC_OWNER, EDITOR, VIEWER).";
        }
        if (role == Role.SYSTEM_ADMIN) {
            return "Không được phép gán vai trò SYSTEM_ADMIN.";
        }
        UUID deptId = resolveDepartmentId(deptStr, deptByName, deptById, defaultDeptId);
        if (deptId == null) {
            return "Không tìm thấy phòng ban '" + deptStr + "' trong công ty.";
        }
        return null;
    }

    private UUID resolveDepartmentId(
            String deptStr,
            Map<String, UUID> deptByName,
            Map<String, UUID> deptById,
            UUID defaultDeptId
    ) {
        if (deptStr == null || deptStr.isBlank()) {
            return defaultDeptId;
        }
        String key = deptStr.trim().toLowerCase(Locale.ROOT);
        if (deptById.containsKey(key)) {
            return deptById.get(key);
        }
        return deptByName.get(key);
    }

    private boolean isHeaderLine(String firstLine) {
        String lower = firstLine.toLowerCase(Locale.ROOT);
        return lower.contains("email") && (lower.contains("fullname") || lower.contains("full_name") || lower.contains("họ"));
    }

    private List<String> parseCsvRow(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                cells.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        cells.add(current.toString());
        return cells;
    }

    private String generateTempPassword() {
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(TEMP_PWD_CHARS.charAt(secureRandom.nextInt(TEMP_PWD_CHARS.length())));
        }
        return sb.toString();
    }
}
