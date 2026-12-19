package com.pulsewiki.rag.dto.request;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.util.Set;
import java.util.UUID;

/**
 * Ngữ cảnh quyền truy cập dùng cho truy vấn Hybrid RAG Pre-filtering (`BR-SEC-01`, `BR-M4-01`, `UC-12`).
 *
 * <p>Chứa thông tin tổ chức ({@code orgId}), người dùng ({@code userId}), vai trò ({@code role})
 * và danh sách phòng ban ({@code departmentIds}) được xác thực từ JWT / DB.
 */
public record RagPermissionContext(
        UUID orgId,
        UUID userId,
        Role role,
        Set<UUID> departmentIds
) {
    public RagPermissionContext {
        departmentIds = departmentIds == null ? Set.of() : Set.copyOf(departmentIds);
    }

    /**
     * Khởi tạo ngữ cảnh quyền RAG từ {@link UserPrincipal} hiện tại.
     */
    public static RagPermissionContext from(UserPrincipal principal) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_REVOKED", "Phiên đăng nhập không hợp lệ.");
        }
        return new RagPermissionContext(
                principal.orgId(),
                principal.userId(),
                principal.role(),
                principal.departmentIds()
        );
    }

    /**
     * Kiểm tra tính hợp lệ của ngữ cảnh tổ chức; chặn tuyệt đối {@code SYSTEM_ADMIN} đọc dữ liệu RAG tenant (`BR-SEC-01`).
     */
    public void requireCompanyContext() {
        if (role == Role.SYSTEM_ADMIN || orgId == null || userId == null || role == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Quản trị viên nền tảng hoặc phiên không hợp lệ không được phép truy vấn tri thức tổ chức."
            );
        }
    }

    public boolean isCompanyAdmin() {
        return role == Role.COMPANY_ADMIN;
    }
}
