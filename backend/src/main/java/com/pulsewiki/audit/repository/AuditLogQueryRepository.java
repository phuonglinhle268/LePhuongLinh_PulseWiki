package com.pulsewiki.audit.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.dto.request.AuditLogQueryFilter;
import com.pulsewiki.audit.dto.response.AuditLogResponse;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.dto.response.PagedResponse;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Repository truy vấn chỉ đọc (Read-only) trên bảng audit_logs bằng SQL có tham số hóa (KAN-20 / UC-21).
 *
 * <p>Mọi truy vấn bắt buộc lọc cứng theo org_id lấy từ JWT SecurityContext; với vai trò DOC_OWNER
 * giới hạn thêm trong phạm vi các phòng ban mà DOC_OWNER phụ trách (theo Ma trận phân quyền SRS §2.2).
 */
@Repository
public class AuditLogQueryRepository {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AuditLogQueryRepository(NamedParameterJdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * Tra cứu danh sách nhật ký kiểm toán có phân trang và lọc động an toàn.
     *
     * @param orgId mã công ty bắt buộc lấy từ SecurityContext
     * @param principal thông tin người tra cứu (dùng để thu hẹp phạm vi cho DOC_OWNER)
     * @param filter bộ lọc action, actorId, targetType, targetId, from, to
     * @param page chỉ số trang (>= 0)
     * @param size số dòng mỗi trang (1..100)
     * @return kết quả phân trang chuẩn PagedResponse
     */
    public PagedResponse<AuditLogResponse> findLogs(
            UUID orgId,
            UserPrincipal principal,
            AuditLogQueryFilter filter,
            int page,
            int size
    ) {
        StringBuilder whereClause = new StringBuilder(" WHERE a.org_id = :orgId ");
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("orgId", orgId);

        // Nếu người xem là DOC_OWNER (không phải COMPANY_ADMIN) -> chỉ xem log trong phạm vi phòng ban phụ trách & bản thân
        if (principal.role() == Role.DOC_OWNER) {
            Set<UUID> deptIds = principal.departmentIds();
            params.addValue("viewerUserId", principal.userId());
            if (deptIds.isEmpty()) {
                whereClause.append(" AND a.actor_id = :viewerUserId ");
            } else {
                params.addValue("deptIds", deptIds);
                whereClause.append(
                        " AND (a.actor_id = :viewerUserId " +
                                "OR a.actor_id IN (SELECT ud.user_id FROM user_departments ud WHERE ud.department_id IN (:deptIds)) " +
                                "OR (a.target_type = 'DEPARTMENT' AND a.target_id IN (:deptIds))) "
                );
            }
        }

        // Áp dụng các bộ lọc tùy chọn từ query params
        if (filter != null) {
            if (filter.action() != null && !filter.action().isBlank()) {
                whereClause.append(" AND a.action = :action ");
                params.addValue("action", filter.action().trim().toUpperCase(Locale.ROOT));
            }
            if (filter.actorId() != null) {
                whereClause.append(" AND a.actor_id = :actorId ");
                params.addValue("actorId", filter.actorId());
            }
            if (filter.targetType() != null && !filter.targetType().isBlank()) {
                whereClause.append(" AND a.target_type = :targetType ");
                params.addValue("targetType", filter.targetType().trim().toUpperCase(Locale.ROOT));
            }
            if (filter.targetId() != null) {
                whereClause.append(" AND a.target_id = :targetId ");
                params.addValue("targetId", filter.targetId());
            }
            if (filter.from() != null) {
                whereClause.append(" AND a.created_at >= :fromTs ");
                params.addValue("fromTs", Timestamp.from(filter.from()));
            }
            if (filter.to() != null) {
                whereClause.append(" AND a.created_at <= :toTs ");
                params.addValue("toTs", Timestamp.from(filter.to()));
            }
        }

        // Đếm tổng số bản ghi khớp điều kiện
        String countSql = "SELECT COUNT(*) FROM audit_logs a " + whereClause;
        Long totalCount = jdbcTemplate.queryForObject(countSql, params, Long.class);
        long totalElements = totalCount == null ? 0L : totalCount;

        if (totalElements == 0L) {
            return PagedResponse.of(List.of(), page, size, 0L);
        }

        // Truy vấn danh sách phân trang sắp xếp mới nhất trước (khớp index idx_audit_org_created)
        params.addValue("limit", size);
        params.addValue("offset", (long) page * size);

        String selectSql = "SELECT a.id, a.org_id, a.actor_id, u.email AS actor_email, u.full_name AS actor_full_name, " +
                "a.action, a.target_type, a.target_id, a.metadata_jsonb::text AS metadata_text, a.created_at " +
                "FROM audit_logs a " +
                "LEFT JOIN users u ON u.id = a.actor_id " +
                whereClause +
                "ORDER BY a.created_at DESC, a.id DESC " +
                "LIMIT :limit OFFSET :offset";

        List<AuditLogResponse> items = jdbcTemplate.query(selectSql, params, (rs, rowNum) -> {
            Timestamp createdTs = rs.getTimestamp("created_at");
            Instant createdAt = createdTs == null ? null : createdTs.toInstant();
            return new AuditLogResponse(
                    rs.getObject("id", UUID.class),
                    rs.getObject("org_id", UUID.class),
                    rs.getObject("actor_id", UUID.class),
                    rs.getString("actor_email"),
                    rs.getString("actor_full_name"),
                    rs.getString("action"),
                    rs.getString("target_type"),
                    rs.getObject("target_id", UUID.class),
                    parseMetadata(rs.getString("metadata_text")),
                    createdAt
            );
        });

        return PagedResponse.of(items, page, size, totalElements);
    }

    private Map<String, Object> parseMetadata(String jsonText) {
        if (jsonText == null || jsonText.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(jsonText, MAP_TYPE);
        } catch (Exception ex) {
            return Collections.emptyMap();
        }
    }
}
