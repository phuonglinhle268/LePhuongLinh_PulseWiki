package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.UpdateProfileRequest;
import com.pulsewiki.auth.dto.response.ProfileResponse;
import com.pulsewiki.auth.dto.response.RevokeSessionsResponse;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Dịch vụ quản lý Hồ sơ Cá nhân và Thu hồi phiên đăng nhập cho mọi vai trò (KAN-161).
 *
 * <p>Quy tắc bảo mật:
 * - Luôn đọc định danh người dùng từ {@link UserPrincipal} trong {@code SecurityContext} (BR-SEC-01).
 * - Chỉ cho phép cập nhật {@code fullName} và {@code avatarUrl}; không cho phép tự sửa {@code role}, {@code orgId}, {@code status} hay phòng ban.
 * - Kiểm tra Magic Bytes ảnh đại diện (PNG/JPEG/WEBP, tối đa 2MB), lưu bằng UUID key và chống Path Traversal (Quy tắc bất biến #8).
 * - Ghi nhận Audit Log sạch PII (UC-20) khi cập nhật hồ sơ hoặc thu hồi phiên (BR-CONS-04).
 */
@Service
public class ProfileService {

    public static final long MAX_AVATAR_SIZE_BYTES = 2L * 1024L * 1024L;
    private static final Pattern SAFE_AVATAR_FILENAME =
            Pattern.compile("^[a-f0-9-]+\\.(png|jpg|webp)$");

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final DepartmentRepository departmentRepository;
    private final AuditEventService auditEventService;
    private final Path avatarRootDir;

    public ProfileService(
            UserRepository userRepository,
            OrganizationRepository organizationRepository,
            DepartmentRepository departmentRepository,
            AuditEventService auditEventService
    ) {
        this(userRepository, organizationRepository, departmentRepository, auditEventService, "./storage");
    }

    @Autowired
    public ProfileService(
            UserRepository userRepository,
            OrganizationRepository organizationRepository,
            DepartmentRepository departmentRepository,
            AuditEventService auditEventService,
            @Value("${pulsewiki.storage.local-dir:./storage}") String storageLocalDir
    ) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.departmentRepository = departmentRepository;
        this.auditEventService = auditEventService;
        String base = (storageLocalDir == null || storageLocalDir.isBlank()) ? "./storage" : storageLocalDir;
        this.avatarRootDir = Paths.get(base).toAbsolutePath().normalize().resolve("avatars");
    }

    /**
     * Lấy thông tin hồ sơ cá nhân mới nhất từ cơ sở dữ liệu (bao gồm tên tổ chức và phòng ban).
     */
    @Transactional(readOnly = true)
    public ProfileResponse getProfile(UserPrincipal principal) {
        UserEntity user = loadActiveUser(principal);
        return toProfileResponse(user);
    }

    /**
     * Cập nhật họ tên hiển thị và đường dẫn ảnh đại diện (tùy chọn) của người dùng đang đăng nhập.
     */
    @Transactional
    public ProfileResponse updateProfile(UserPrincipal principal, UpdateProfileRequest request) {
        UserEntity user = loadActiveUser(principal);
        String normalizedFullName = request.fullName() == null
                ? ""
                : request.fullName().trim().replaceAll("\\s+", " ");

        if (normalizedFullName.length() < 2 || normalizedFullName.length() > 150) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Họ và tên phải từ 2 đến 150 ký tự."
            );
        }

        List<String> updatedFields = new ArrayList<>();
        updatedFields.add("fullName");
        user.setFullName(normalizedFullName);

        if (request.avatarUrl() != null) {
            String normalizedAvatar = normalizeAndValidateAvatarUrl(request.avatarUrl());
            user.setAvatarUrl(normalizedAvatar);
            updatedFields.add("avatarUrl");
        }

        user = userRepository.save(user);

        // Chỉ ghi tên trường thay đổi, tuyệt đối không ghi raw PII vào metadata audit_logs
        auditEventService.record(
                user.getOrgId(),
                user.getId(),
                "UPDATE_PROFILE",
                "USER",
                user.getId(),
                Map.of("updatedFields", updatedFields)
        );

        return toProfileResponse(user);
    }

    /**
     * Tải lên ảnh đại diện từ máy (PNG/JPEG/WEBP, tối đa 2MB, kiểm tra Magic Bytes).
     */
    @Transactional
    public ProfileResponse uploadAvatar(UserPrincipal principal, MultipartFile file) {
        UserEntity user = loadActiveUser(principal);
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Vui lòng chọn tệp ảnh đại diện.");
        }
        if (file.getSize() > MAX_AVATAR_SIZE_BYTES) {
            throw new ApiException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "FILE_TOO_LARGE",
                    "Kích thước ảnh đại diện tối đa là 2MB."
            );
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Không thể đọc tệp ảnh tải lên.");
        }

        String ext = detectSafeImageExtension(bytes);
        if (ext == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE_TYPE",
                    "Chỉ hỗ trợ tệp ảnh định dạng PNG, JPEG hoặc WEBP hợp lệ."
            );
        }

        String fileName = UUID.randomUUID() + "." + ext;
        Path userDir = avatarRootDir.resolve(user.getId().toString()).normalize();
        if (!userDir.startsWith(avatarRootDir)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Đường dẫn lưu trữ không hợp lệ.");
        }

        try {
            Files.createDirectories(userDir);
            Path targetFile = userDir.resolve(fileName).normalize();
            Files.write(targetFile, bytes, StandardOpenOption.CREATE_NEW);
        } catch (IOException ex) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "STORAGE_ERROR",
                    "Không thể lưu ảnh đại diện xuống hệ thống."
            );
        }

        String avatarPath = "/api/v1/profile/avatar/" + user.getId() + "/" + fileName;
        user.setAvatarUrl(avatarPath);
        user = userRepository.save(user);

        auditEventService.record(
                user.getOrgId(),
                user.getId(),
                "UPDATE_PROFILE",
                "USER",
                user.getId(),
                Map.of("updatedFields", List.of("avatarUrl"))
        );

        return toProfileResponse(user);
    }

    /**
     * Đọc tệp ảnh đại diện đã lưu cục bộ (chống Path Traversal bằng UUID + regex).
     */
    public LoadedAvatar loadAvatar(UUID userId, String fileName) {
        if (userId == null || fileName == null || !SAFE_AVATAR_FILENAME.matcher(fileName).matches()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không tìm thấy ảnh đại diện.");
        }
        Path target = avatarRootDir.resolve(userId.toString()).resolve(fileName).normalize();
        if (!target.startsWith(avatarRootDir) || !Files.exists(target) || !Files.isRegularFile(target)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không tìm thấy ảnh đại diện.");
        }

        try {
            byte[] content = Files.readAllBytes(target);
            String mediaType = switch (fileName.substring(fileName.lastIndexOf('.') + 1)) {
                case "png" -> "image/png";
                case "webp" -> "image/webp";
                default -> "image/jpeg";
            };
            return new LoadedAvatar(content, mediaType);
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không thể đọc ảnh đại diện.");
        }
    }

    /**
     * Thu hồi toàn bộ phiên đăng nhập hiện có bằng cách tăng {@code token_version + 1} (BR-CONS-04).
     */
    @Transactional
    public RevokeSessionsResponse revokeAllSessions(UserPrincipal principal) {
        UserEntity user = loadActiveUser(principal);
        int nextVersion = user.getTokenVersion() + 1;
        user.setTokenVersion(nextVersion);
        userRepository.save(user);

        auditEventService.record(
                user.getOrgId(),
                user.getId(),
                "REVOKE_SESSIONS",
                "USER",
                user.getId(),
                Map.of("tokenVersion", nextVersion)
        );

        return new RevokeSessionsResponse(
                "Đã thu hồi toàn bộ phiên đăng nhập trên các thiết bị khác.",
                nextVersion
        );
    }

    private String normalizeAndValidateAvatarUrl(String rawUrl) {
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        boolean validHttp = lower.startsWith("https://") || lower.startsWith("http://");
        boolean validInternal = trimmed.startsWith("/api/v1/profile/avatar/");
        if (!validHttp && !validInternal) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Đường dẫn ảnh đại diện phải bắt đầu bằng http:// hoặc https://."
            );
        }
        return trimmed;
    }

    private String detectSafeImageExtension(byte[] bytes) {
        if (bytes.length < 12) {
            return null;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "png";
        }
        // JPEG: FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        // WEBP: RIFF....WEBP
        if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private UserEntity loadActiveUser(UserPrincipal principal) {
        if (principal == null || principal.userId() == null) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "AUTH_TOKEN_REVOKED",
                    "Phiên đăng nhập không hợp lệ."
            );
        }
        UserEntity user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "AUTH_TOKEN_REVOKED",
                        "Tài khoản không tồn tại hoặc đã bị vô hiệu hóa."
                ));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "AUTH_TOKEN_REVOKED",
                    "Tài khoản đã bị vô hiệu hóa hoặc chưa được kích hoạt."
            );
        }
        return user;
    }

    private ProfileResponse toProfileResponse(UserEntity user) {
        String orgName = null;
        String orgSlug = null;
        if (user.getOrgId() != null) {
            OrganizationEntity org = organizationRepository.findById(user.getOrgId()).orElse(null);
            if (org != null) {
                orgName = org.getName();
                orgSlug = org.getSlug();
            }
        }

        List<UUID> deptIds = userRepository.findDepartmentIdsByUserId(user.getId());
        List<ProfileResponse.DepartmentSummary> departments = (user.getOrgId() != null && !deptIds.isEmpty())
                ? departmentRepository.findByOrgIdAndIdInAndDeletedAtIsNull(user.getOrgId(), deptIds).stream()
                        .map(d -> new ProfileResponse.DepartmentSummary(d.getId(), d.getName()))
                        .toList()
                : List.of();

        return new ProfileResponse(
                user.getId(),
                user.getOrgId(),
                orgName,
                orgSlug,
                user.getEmail(),
                user.getFullName(),
                user.getAvatarUrl(),
                user.getRole(),
                user.getStatus(),
                user.getTokenVersion(),
                departments,
                user.getCreatedAt()
        );
    }

    public record LoadedAvatar(byte[] content, String mediaType) {
    }
}
