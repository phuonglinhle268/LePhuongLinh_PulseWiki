package com.pulsewiki.idp.repository;

import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.idp.dto.response.MatchedDocumentInfo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Kho truy vấn phát hiện trùng lặp tuyệt đối (SHA-256) và tương đồng tiêu đề (`pg_trgm`)
 * trong cùng tổ chức `org_id` (loại trừ tài liệu đã xóa mềm) — UC-10 / KAN-30.
 */
@Repository
public class IdpMatchRepository {

    private static final double MIN_TITLE_SIMILARITY = 0.45d;

    private final JdbcTemplate jdbcTemplate;

    public IdpMatchRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Tìm tài liệu khớp nhất trong công ty:
     * 1. Ưu tiên khớp tuyệt đối mã băm SHA-256 (`EXACT_HASH`).
     * 2. Nếu không trùng hash, tìm tài liệu có tiêu đề tương đồng cao nhất bằng `pg_trgm` (`SIMILAR_TITLE`).
     */
    public Optional<MatchedDocumentInfo> findBestMatch(
            UUID orgId,
            String fileSha256,
            String textSha256,
            String candidateTitle
    ) {
        Optional<MatchedDocumentInfo> exactMatch = findByContentHash(orgId, fileSha256, textSha256);
        if (exactMatch.isPresent()) {
            return exactMatch;
        }
        if (candidateTitle == null || candidateTitle.isBlank()) {
            return Optional.empty();
        }
        return findBySimilarTitle(orgId, candidateTitle.trim());
    }

    private Optional<MatchedDocumentInfo> findByContentHash(UUID orgId, String fileSha256, String textSha256) {
        String sql = """
                SELECT d.id, d.title, COALESCE(dv.version_label, 'v1.0') AS version_label, d.status
                FROM documents d
                JOIN document_versions dv ON dv.document_id = d.id
                WHERE d.org_id = ?
                  AND d.deleted_at IS NULL
                  AND d.status <> 'DELETED'
                  AND (dv.content_hash = ? OR dv.content_hash = ?)
                ORDER BY d.updated_at DESC
                LIMIT 1
                """;
        List<MatchedDocumentInfo> rows = jdbcTemplate.query(
                sql,
                (rs, rowNum) -> mapRow(
                        UUID.fromString(rs.getString("id")),
                        rs.getString("title"),
                        rs.getString("version_label"),
                        DocumentStatus.valueOf(rs.getString("status")),
                        "EXACT_HASH",
                        1.0d
                ),
                orgId, fileSha256, textSha256
        );
        return rows.stream().findFirst();
    }

    private Optional<MatchedDocumentInfo> findBySimilarTitle(UUID orgId, String candidateTitle) {
        String sql = """
                SELECT d.id,
                       d.title,
                       COALESCE(dv.version_label, 'v1.0') AS version_label,
                       d.status,
                       similarity(LOWER(d.title), LOWER(?)) AS sim_score
                FROM documents d
                LEFT JOIN document_versions dv ON dv.id = d.current_version_id
                WHERE d.org_id = ?
                  AND d.deleted_at IS NULL
                  AND d.status <> 'DELETED'
                  AND similarity(LOWER(d.title), LOWER(?)) >= ?
                ORDER BY sim_score DESC, d.updated_at DESC
                LIMIT 1
                """;
        List<MatchedDocumentInfo> rows = jdbcTemplate.query(
                sql,
                (rs, rowNum) -> mapRow(
                        UUID.fromString(rs.getString("id")),
                        rs.getString("title"),
                        rs.getString("version_label"),
                        DocumentStatus.valueOf(rs.getString("status")),
                        "SIMILAR_TITLE",
                        rs.getDouble("sim_score")
                ),
                candidateTitle, orgId, candidateTitle, MIN_TITLE_SIMILARITY
        );
        return rows.stream().findFirst();
    }

    private MatchedDocumentInfo mapRow(
            UUID docId,
            String title,
            String versionLabel,
            DocumentStatus status,
            String matchType,
            double score
    ) {
        return new MatchedDocumentInfo(
                docId,
                title,
                versionLabel,
                status,
                "/documents/" + docId,
                matchType,
                Math.round(score * 100.0d) / 100.0d
        );
    }
}
