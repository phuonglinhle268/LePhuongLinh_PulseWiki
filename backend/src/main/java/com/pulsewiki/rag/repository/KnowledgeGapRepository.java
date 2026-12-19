package com.pulsewiki.rag.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Kho truy vấn {@code knowledge_gaps} sử dụng {@code pgvector} để gom nhóm các câu hỏi chưa có tài liệu trả lời
 * có độ tương đồng cosine {@code >= 0.85} trong cùng {@code org_id} (KAN-37, UC-13).
 */
@Repository
public class KnowledgeGapRepository {

    private static final String FIND_SIMILAR_SQL = """
            SELECT id
            FROM knowledge_gaps
            WHERE org_id = :orgId
              AND status = 'OPEN'
              AND question_embedding IS NOT NULL
              AND (1.0 - (question_embedding <=> CAST(:queryVector AS vector))) >= :minSimilarity
            ORDER BY (question_embedding <=> CAST(:queryVector AS vector)) ASC
            LIMIT 1
            """;

    private static final String INCREMENT_FREQ_SQL = """
            UPDATE knowledge_gaps
            SET frequency = frequency + 1
            WHERE id = :gapId
            """;

    private static final String INSERT_GAP_SQL = """
            INSERT INTO knowledge_gaps (
                id, org_id, department_id, question, question_embedding, frequency, status, asked_by
            ) VALUES (
                :id, :orgId, :departmentId, :question, CAST(:queryVector AS vector), 1, 'OPEN', :askedBy
            )
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public KnowledgeGapRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Tìm bản ghi {@code knowledge_gaps} đang {@code OPEN} trong cùng {@code org_id} có cosine {@code >= minSimilarity}.
     */
    public Optional<UUID> findMostSimilarOpenGap(UUID orgId, float[] questionEmbedding, double minSimilarity) {
        if (orgId == null || questionEmbedding == null || questionEmbedding.length == 0) {
            return Optional.empty();
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("orgId", orgId)
                .addValue("queryVector", toPgVectorLiteral(questionEmbedding))
                .addValue("minSimilarity", minSimilarity);

        List<UUID> rows = jdbcTemplate.query(
                FIND_SIMILAR_SQL,
                params,
                (rs, rowNum) -> UUID.fromString(rs.getString("id"))
        );
        return rows.stream().findFirst();
    }

    /**
     * Tăng bộ đếm {@code frequency} khi phát hiện câu hỏi trùng ý.
     */
    public void incrementFrequency(UUID gapId) {
        jdbcTemplate.update(INCREMENT_FREQ_SQL, new MapSqlParameterSource("gapId", gapId));
    }

    /**
     * Tạo mới bản ghi {@code knowledge_gaps} ở trạng thái {@code OPEN}.
     */
    public UUID insertOpenGap(
            UUID orgId,
            UUID departmentId,
            String sanitizedQuestion,
            float[] questionEmbedding,
            UUID askedBy
    ) {
        UUID id = UUID.randomUUID();
        String vectorLiteral = (questionEmbedding == null || questionEmbedding.length == 0)
                ? null
                : toPgVectorLiteral(questionEmbedding);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("orgId", orgId)
                .addValue("departmentId", departmentId)
                .addValue("question", sanitizedQuestion)
                .addValue("queryVector", vectorLiteral)
                .addValue("askedBy", askedBy);

        jdbcTemplate.update(INSERT_GAP_SQL, params);
        return id;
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
