package com.pulsewiki.rag.repository;

import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.rag.dto.request.HybridSearchFilter;
import com.pulsewiki.rag.dto.request.RagPermissionContext;
import com.pulsewiki.rag.dto.response.HybridSearchCandidate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.SqlTypeValue;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Kho truy vấn Hybrid Search (Full-Text Search {@code tsvector} + Semantic Vector {@code pgvector})
 * có lọc quyền truy cập trước truy xuất ({@code Pre-filtering}) trực tiếp trong SQL {@code WHERE} (KAN-34).
 *
 * <p>Tuân thủ quy tắc bất biến {@code BR-M4-01} và {@code BR-SEC-01}:
 * <ul>
 *   <li>Cả FTS và Vector Search dùng chung một mệnh đề {@code WHERE} duy nhất.</li>
 *   <li>Lọc {@code org_id}, {@code deleted_at IS NULL}, trạng thái hiệu lực, {@code ai_indexable = TRUE},
 *       {@code index_status = 'INDEXED'}, phiên bản {@code CURRENT}, ngày hiệu lực và quyền đọc
 *       ({@code PUBLIC_ORG / DEPARTMENT / RESTRICTED + document_acl}) trước khi xếp hạng/trả kết quả.</li>
 * </ul>
 */
@Repository
public class HybridSearchRepository {

    public static final int DEFAULT_TOP_K = 20;

    private static final Set<String> VIETNAMESE_STOPWORDS = Set.of(
            "là", "gì", "của", "và", "các", "những", "trong", "tại", "về", "cho",
            "khi", "nào", "bao", "nhiêu", "như", "thế", "có", "được", "không", "hay",
            "hoặc", "với", "từ", "đến", "này", "đó", "hãy", "tôi", "mình", "bạn",
            "ở", "đâu", "gồm", "mấy", "ạ", "nhé", "vậy", "nhỉ", "thì", "mà",
            "để", "theo", "bị", "bởi", "đã", "đang", "sẽ", "cũng", "đều", "rất",
            "quá", "lắm", "công", "ty", "vào", "ra", "nên", "cần", "phải", "nếu"
    );

    /**
     * Mệnh đề {@code WHERE} dùng chung tuyệt đối cho cả FTS và pgvector ({@code BR-M4-01}).
     */
    private static final String PRE_FILTER_WHERE = """
            WHERE d.org_id = :orgId
              AND d.deleted_at IS NULL
              AND d.status IN ('VERIFIED', 'NEEDS_REVIEW', 'CONFLICT')
              AND d.ai_indexable = TRUE
              AND d.index_status = 'INDEXED'
              AND dv.id = d.current_version_id
              AND dv.version_status = 'CURRENT'
              AND (d.effective_date IS NULL OR d.effective_date <= CURRENT_DATE)
              AND (d.expiry_date IS NULL OR d.expiry_date >= CURRENT_DATE)
              AND (CAST(:filterDepartmentId AS uuid) IS NULL OR d.department_id = CAST(:filterDepartmentId AS uuid))
              AND (CAST(:filterDocType AS varchar) IS NULL OR d.doc_type = CAST(:filterDocType AS varchar))
              AND (
                  :isCompanyAdmin = TRUE
                  OR d.security_level = 'PUBLIC_ORG'
                  OR (
                      d.security_level = 'DEPARTMENT'
                      AND (
                          d.department_id = ANY(:deptIds)
                          OR EXISTS (
                              SELECT 1 FROM document_acl acl
                              WHERE acl.document_id = d.id
                                AND (
                                    (acl.grantee_type = 'USER' AND acl.grantee_id = :userId)
                                    OR (acl.grantee_type = 'DEPARTMENT' AND acl.grantee_id = ANY(:deptIds))
                                )
                          )
                      )
                  )
                  OR (
                      d.security_level = 'RESTRICTED'
                      AND (
                          d.owner_id = :userId
                          OR EXISTS (
                              SELECT 1 FROM document_acl acl
                              WHERE acl.document_id = d.id
                                AND (
                                    (acl.grantee_type = 'USER' AND acl.grantee_id = :userId)
                                    OR (acl.grantee_type = 'DEPARTMENT' AND acl.grantee_id = ANY(:deptIds))
                                )
                          )
                      )
                  )
              )
            """;

    private static final String BASE_SELECT_FROM = """
            SELECT
                dc.id AS chunk_id,
                dc.document_id,
                dc.version_id,
                dc.chunk_index,
                dc.page_number,
                dc.section_title,
                dc.content,
                d.title AS document_title,
                d.doc_type,
                d.status AS document_status,
                d.security_level,
                dv.version_label,
            """;

    private static final String BASE_JOIN = """
            FROM document_chunks dc
            JOIN documents d ON d.id = dc.document_id
            JOIN document_versions dv ON dv.id = dc.version_id
            """;

    private static final String FTS_SQL = """
            WITH q AS (
                SELECT NULLIF(replace(plainto_tsquery('simple', :queryText)::text, ' & ', ' | '), '')::tsquery AS tsq
            )
            """
            + BASE_SELECT_FROM
            + "    ts_rank_cd(dc.tsv_content, q.tsq) AS score\n"
            + BASE_JOIN
            + "CROSS JOIN q\n"
            + PRE_FILTER_WHERE
            + """
              AND q.tsq IS NOT NULL
              AND dc.tsv_content @@ q.tsq
            ORDER BY score DESC, dc.chunk_index ASC
            LIMIT :limit
            """;

    private static final String VECTOR_SQL = BASE_SELECT_FROM
            + "    (1.0 - (dc.embedding <=> CAST(:queryVector AS vector))) AS score\n"
            + BASE_JOIN
            + PRE_FILTER_WHERE
            + """
              AND dc.embedding IS NOT NULL
            ORDER BY (dc.embedding <=> CAST(:queryVector AS vector)) ASC, dc.chunk_index ASC
            LIMIT :limit
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public HybridSearchRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Tìm kiếm từ khóa tiếng Việt qua {@code tsvector ('simple')} + {@code ts_rank_cd} có lọc quyền trước truy xuất.
     */
    public List<HybridSearchCandidate> searchFullText(
            RagPermissionContext context,
            String queryText,
            HybridSearchFilter filter,
            int limit
    ) {
        context.requireCompanyContext();
        if (queryText == null || queryText.isBlank() || limit <= 0) {
            return List.of();
        }

        String sanitizedQuery = stripStopwords(queryText);
        MapSqlParameterSource params = buildCommonParams(context, filter, limit)
                .addValue("queryText", sanitizedQuery);

        List<HybridSearchCandidate> raw = jdbcTemplate.query(FTS_SQL, params, candidateRowMapper());
        return assignRanks(raw);
    }

    /**
     * Tìm kiếm ngữ nghĩa bằng {@code pgvector} cosine distance ({@code <=>}) có lọc quyền trước truy xuất.
     */
    public List<HybridSearchCandidate> searchVector(
            RagPermissionContext context,
            float[] queryEmbedding,
            HybridSearchFilter filter,
            int limit
    ) {
        context.requireCompanyContext();
        if (queryEmbedding == null || queryEmbedding.length == 0 || limit <= 0) {
            return List.of();
        }

        MapSqlParameterSource params = buildCommonParams(context, filter, limit)
                .addValue("queryVector", toPgVectorLiteral(queryEmbedding));

        List<HybridSearchCandidate> raw = jdbcTemplate.query(VECTOR_SQL, params, candidateRowMapper());
        return assignRanks(raw);
    }

    private static String stripStopwords(String raw) {
        String trimmed = raw.trim();
        String filtered = Arrays.stream(trimmed.split("[\\s\\p{Punct}]+"))
                .map(t -> t.toLowerCase(Locale.ROOT))
                .filter(t -> !t.isBlank() && !VIETNAMESE_STOPWORDS.contains(t))
                .collect(Collectors.joining(" "));
        return filtered.isBlank() ? trimmed : filtered;
    }

    private MapSqlParameterSource buildCommonParams(
            RagPermissionContext context,
            HybridSearchFilter filter,
            int limit
    ) {
        HybridSearchFilter effectiveFilter = filter == null ? HybridSearchFilter.empty() : filter;
        return new MapSqlParameterSource()
                .addValue("orgId", context.orgId())
                .addValue("userId", context.userId())
                .addValue("isCompanyAdmin", context.isCompanyAdmin())
                .addValue("deptIds", uuidArrayValue(context.departmentIds()))
                .addValue("filterDepartmentId", effectiveFilter.departmentId())
                .addValue("filterDocType", effectiveFilter.docType() == null ? null : effectiveFilter.docType().name())
                .addValue("limit", Math.max(1, limit));
    }

    private static SqlTypeValue uuidArrayValue(Set<UUID> ids) {
        UUID[] array = ids == null ? new UUID[0] : ids.toArray(UUID[]::new);
        return (ps, paramIndex, sqlType, typeName) -> {
            Array sqlArray = ps.getConnection().createArrayOf("uuid", array);
            ps.setArray(paramIndex, sqlArray);
        };
    }

    private static RowMapper<HybridSearchCandidate> candidateRowMapper() {
        return (rs, rowNum) -> mapRow(rs);
    }

    private static HybridSearchCandidate mapRow(ResultSet rs) throws SQLException {
        return new HybridSearchCandidate(
                UUID.fromString(rs.getString("chunk_id")),
                UUID.fromString(rs.getString("document_id")),
                UUID.fromString(rs.getString("version_id")),
                rs.getInt("chunk_index"),
                rs.getInt("page_number"),
                rs.getString("section_title"),
                rs.getString("content"),
                rs.getString("document_title"),
                DocType.valueOf(rs.getString("doc_type")),
                DocumentStatus.valueOf(rs.getString("document_status")),
                SecurityLevel.valueOf(rs.getString("security_level")),
                rs.getString("version_label"),
                rs.getDouble("score"),
                0
        );
    }

    private static List<HybridSearchCandidate> assignRanks(List<HybridSearchCandidate> rows) {
        List<HybridSearchCandidate> ranked = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            HybridSearchCandidate c = rows.get(i);
            ranked.add(new HybridSearchCandidate(
                    c.chunkId(),
                    c.documentId(),
                    c.versionId(),
                    c.chunkIndex(),
                    c.pageNumber(),
                    c.sectionTitle(),
                    c.content(),
                    c.documentTitle(),
                    c.docType(),
                    c.documentStatus(),
                    c.securityLevel(),
                    c.versionLabel(),
                    c.score(),
                    i + 1
            ));
        }
        return List.copyOf(ranked);
    }

    private static String toPgVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 10 + 2);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.US, "%.6f", vector[i]));
        }
        sb.append(']');
        return sb.toString();
    }
}
