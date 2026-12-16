package com.pulsewiki.audit.service;

import com.pulsewiki.audit.dto.request.AuditLogQueryFilter;
import com.pulsewiki.audit.dto.response.AuditLogResponse;
import com.pulsewiki.audit.repository.AuditLogQueryRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.dto.response.PagedResponse;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Dịch vụ nghiệp vụ tra cứu Nhật ký Kiểm toán (Audit Log — KAN-20 / UC-21).
 *
 * <p>Chịu trách nhiệm xác thực phạm vi tổ chức từ JWT, chuẩn hóa phân trang (tối đa 100 dòng/trang)
 * và kiểm tra tính hợp lệ của khoảng thời gian lọc (from <= to).
 */
@Service
public class AuditLogService {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;

    private final AuditLogQueryRepository auditLogQueryRepository;

    public AuditLogService(AuditLogQueryRepository auditLogQueryRepository) {
        this.auditLogQueryRepository = auditLogQueryRepository;
    }

    /**
     * Tra cứu nhật ký kiểm toán của công ty hiện hành theo bộ lọc & phân trang.
     *
     * @param principal người dùng đã xác thực từ JWT SecurityContext
     * @param filter tham số lọc tùy chọn (action, actorId, targetType, targetId, from, to, page, size)
     * @return danh sách nhật ký phân trang chuẩn
     */
    @Transactional(readOnly = true)
    public PagedResponse<AuditLogResponse> queryLogs(UserPrincipal principal, AuditLogQueryFilter filter) {
        UUID orgId = requireOrgId(principal);

        if (filter != null && filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Thời điểm bắt đầu (from) phải nhỏ hơn hoặc bằng thời điểm kết thúc (to)."
            );
        }

        int safePage = (filter == null || filter.page() == null || filter.page() < 0) ? DEFAULT_PAGE : filter.page();
        int requestedSize = (filter == null || filter.size() == null) ? DEFAULT_SIZE : filter.size();
        int safeSize = Math.max(1, Math.min(requestedSize, MAX_SIZE));

        return auditLogQueryRepository.findLogs(orgId, principal, filter, safePage, safeSize);
    }

    private UUID requireOrgId(UserPrincipal principal) {
        if (principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Tài khoản quản trị nền tảng không được tra cứu nhật ký nội bộ công ty."
            );
        }
        return principal.orgId();
    }
}
