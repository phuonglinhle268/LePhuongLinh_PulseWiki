package com.pulsewiki.quality.service;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.quality.dto.response.HealthDashboardResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Dịch vụ tổng hợp chỉ số Health Dashboard thời gian thực (`UC-19`, `KAN-44`).
 */
@Service
public class HealthDashboardService {

    private final JdbcTemplate jdbcTemplate;

    public HealthDashboardService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public HealthDashboardResponse getHealth(UserPrincipal principal) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null
                || (principal.role() != Role.COMPANY_ADMIN && principal.role() != Role.DOC_OWNER)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Chỉ Company Admin hoặc Doc Owner mới có quyền xem Health Dashboard."
            );
        }
        UUID orgId = principal.orgId();

        long totalActive = count(
                "SELECT COUNT(*) FROM documents WHERE org_id = ? AND deleted_at IS NULL AND status NOT IN ('ARCHIVED', 'DELETED')",
                orgId
        );
        long verified = count(
                "SELECT COUNT(*) FROM documents WHERE org_id = ? AND deleted_at IS NULL AND status = 'VERIFIED'",
                orgId
        );
        long needsReview = count(
                "SELECT COUNT(*) FROM documents WHERE org_id = ? AND deleted_at IS NULL AND status = 'NEEDS_REVIEW'",
                orgId
        );
        long conflict = count(
                "SELECT COUNT(*) FROM documents WHERE org_id = ? AND deleted_at IS NULL AND status = 'CONFLICT'",
                orgId
        );
        long pendingProposals = count(
                "SELECT COUNT(*) FROM change_proposals WHERE org_id = ? AND status = 'PENDING'",
                orgId
        );
        long openGaps = count(
                "SELECT COUNT(*) FROM knowledge_gaps WHERE org_id = ? AND status = 'OPEN'",
                orgId
        );

        double verifiedPct = totalActive == 0
                ? 0.0d
                : Math.round((verified * 1000.0d) / totalActive) / 10.0d;

        List<HealthDashboardResponse.FailedIndexDocumentItem> failedDocs = jdbcTemplate.query(
                """
                SELECT id, title, index_status, updated_at
                FROM documents
                WHERE org_id = ?
                  AND deleted_at IS NULL
                  AND ai_indexable = TRUE
                  AND index_status IN ('FAILED', 'PENDING')
                ORDER BY updated_at DESC
                LIMIT 20
                """,
                (rs, rowNum) -> {
                    Timestamp ts = rs.getTimestamp("updated_at");
                    return new HealthDashboardResponse.FailedIndexDocumentItem(
                            UUID.fromString(rs.getString("id")),
                            rs.getString("title"),
                            rs.getString("index_status"),
                            ts == null ? Instant.now() : ts.toInstant()
                    );
                },
                orgId
        );

        return new HealthDashboardResponse(
                totalActive,
                verified,
                verifiedPct,
                pendingProposals,
                needsReview,
                conflict,
                openGaps,
                failedDocs
        );
    }

    private long count(String sql, UUID orgId) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class, orgId);
        return value == null ? 0L : value;
    }
}
