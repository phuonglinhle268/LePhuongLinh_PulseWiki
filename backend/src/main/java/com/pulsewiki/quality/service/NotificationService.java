package com.pulsewiki.quality.service;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.quality.dto.response.NotificationItemResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Dịch vụ đọc và đánh dấu đã đọc thông báo nội bộ ({@code notifications}, KAN-44).
 */
@Service
public class NotificationService {

    private final JdbcTemplate jdbcTemplate;

    public NotificationService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public List<NotificationItemResponse> listMyNotifications(UserPrincipal principal) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_FORBIDDEN", "Không có quyền truy cập thông báo tổ chức.");
        }
        return jdbcTemplate.query(
                """
                SELECT id, type, title, target_id, is_read, created_at
                FROM notifications
                WHERE org_id = ? AND recipient_id = ?
                ORDER BY created_at DESC
                LIMIT 200
                """,
                (rs, rowNum) -> {
                    String targetStr = rs.getString("target_id");
                    Timestamp ts = rs.getTimestamp("created_at");
                    return new NotificationItemResponse(
                            UUID.fromString(rs.getString("id")),
                            rs.getString("type"),
                            rs.getString("title"),
                            targetStr == null ? null : UUID.fromString(targetStr),
                            rs.getBoolean("is_read"),
                            ts == null ? Instant.now() : ts.toInstant()
                    );
                },
                principal.orgId(),
                principal.userId()
        );
    }

    @Transactional
    public void markAsRead(UserPrincipal principal, UUID notificationId) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_FORBIDDEN", "Không có quyền thao tác thông báo.");
        }
        int updated = jdbcTemplate.update(
                "UPDATE notifications SET is_read = TRUE WHERE id = ? AND org_id = ? AND recipient_id = ?",
                notificationId,
                principal.orgId(),
                principal.userId()
        );
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không tìm thấy thông báo.");
        }
    }

    /**
     * Đánh dấu toàn bộ thông báo chưa đọc của người dùng hiện tại là đã đọc (KAN-164).
     */
    @Transactional
    public void markAllAsRead(UserPrincipal principal) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_FORBIDDEN", "Không có quyền thao tác thông báo.");
        }
        jdbcTemplate.update(
                "UPDATE notifications SET is_read = TRUE WHERE org_id = ? AND recipient_id = ? AND is_read = FALSE",
                principal.orgId(),
                principal.userId()
        );
    }
}
