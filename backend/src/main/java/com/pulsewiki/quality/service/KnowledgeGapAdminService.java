package com.pulsewiki.quality.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.service.DocumentAccessService;
import com.pulsewiki.quality.dto.response.KnowledgeGapItemResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ quản trị &amp; xử lý hàng đợi {@code Knowledge Gap} (`UC-19` bước 2, `AT-09`, `KAN-44`):
 * cho phép {@code DOC_OWNER} / {@code COMPANY_ADMIN} xem danh sách theo tần suất,
 * đánh dấu {@code RESOLVED} (gắn bài viết mới) hoặc {@code DISMISSED} (kèm lý do).
 */
@Service
public class KnowledgeGapAdminService {

    private final JdbcTemplate jdbcTemplate;
    private final DocumentAccessService documentAccessService;
    private final AuditEventService auditEventService;

    public KnowledgeGapAdminService(
            JdbcTemplate jdbcTemplate,
            DocumentAccessService documentAccessService,
            AuditEventService auditEventService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.documentAccessService = documentAccessService;
        this.auditEventService = auditEventService;
    }

    @Transactional(readOnly = true)
    public List<KnowledgeGapItemResponse> listGaps(UserPrincipal principal, String status) {
        UUID orgId = requireGovernanceOrgId(principal);
        String effectiveStatus = (status == null || status.isBlank()) ? "OPEN" : status.trim().toUpperCase();
        return jdbcTemplate.query(
                """
                SELECT id, department_id, question, frequency, status, resolved_document_id, dismiss_reason, created_at
                FROM knowledge_gaps
                WHERE org_id = ? AND status = ?
                ORDER BY frequency DESC, created_at DESC
                LIMIT 100
                """,
                (rs, rowNum) -> mapRow(rs),
                orgId,
                effectiveStatus
        );
    }

    @Transactional
    public KnowledgeGapItemResponse resolveGap(UserPrincipal principal, UUID gapId, UUID resolvedDocumentId) {
        UUID orgId = requireGovernanceOrgId(principal);
        documentAccessService.loadActiveDocumentInOrg(resolvedDocumentId, orgId);

        int updated = jdbcTemplate.update(
                "UPDATE knowledge_gaps SET status = 'RESOLVED', resolved_document_id = ? WHERE id = ? AND org_id = ?",
                resolvedDocumentId,
                gapId,
                orgId
        );
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không tìm thấy Knowledge Gap.");
        }

        auditEventService.record(
                orgId,
                principal.userId(),
                "RESOLVE_KNOWLEDGE_GAP",
                "KNOWLEDGE_GAP",
                gapId,
                Map.of("resolvedDocumentId", resolvedDocumentId.toString())
        );

        return loadGap(gapId, orgId);
    }

    @Transactional
    public KnowledgeGapItemResponse dismissGap(UserPrincipal principal, UUID gapId, String reason) {
        UUID orgId = requireGovernanceOrgId(principal);

        int updated = jdbcTemplate.update(
                "UPDATE knowledge_gaps SET status = 'DISMISSED', dismiss_reason = ? WHERE id = ? AND org_id = ?",
                reason.trim(),
                gapId,
                orgId
        );
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không tìm thấy Knowledge Gap.");
        }

        auditEventService.record(
                orgId,
                principal.userId(),
                "DISMISS_KNOWLEDGE_GAP",
                "KNOWLEDGE_GAP",
                gapId,
                Map.of("reasonLength", reason.trim().length())
        );

        return loadGap(gapId, orgId);
    }

    private KnowledgeGapItemResponse loadGap(UUID gapId, UUID orgId) {
        return jdbcTemplate.queryForObject(
                """
                SELECT id, department_id, question, frequency, status, resolved_document_id, dismiss_reason, created_at
                FROM knowledge_gaps
                WHERE id = ? AND org_id = ?
                """,
                (rs, rowNum) -> mapRow(rs),
                gapId,
                orgId
        );
    }

    private static KnowledgeGapItemResponse mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        String deptStr = rs.getString("department_id");
        String resolvedStr = rs.getString("resolved_document_id");
        Timestamp ts = rs.getTimestamp("created_at");
        return new KnowledgeGapItemResponse(
                UUID.fromString(rs.getString("id")),
                deptStr == null ? null : UUID.fromString(deptStr),
                rs.getString("question"),
                rs.getInt("frequency"),
                rs.getString("status"),
                resolvedStr == null ? null : UUID.fromString(resolvedStr),
                rs.getString("dismiss_reason"),
                ts == null ? Instant.now() : ts.toInstant()
        );
    }

    private static UUID requireGovernanceOrgId(UserPrincipal principal) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null
                || (principal.role() != Role.COMPANY_ADMIN && principal.role() != Role.DOC_OWNER)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Chỉ Company Admin hoặc Doc Owner mới có quyền quản lý Knowledge Gap."
            );
        }
        return principal.orgId();
    }
}
