package com.pulsewiki.idp.repository;

import com.pulsewiki.idp.dto.response.DocumentChunkDraft;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Kho lưu trữ JDBC thao tác trực tiếp bảng {@code document_chunks} kèm cột {@code vector(768)} của pgvector (KAN-31).
 */
@Repository
public class DocumentChunkRepository {

    private static final String INSERT_CHUNK_SQL = """
            INSERT INTO document_chunks (
                id, document_id, version_id, chunk_index, page_number, section_title, content, embedding
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?::vector)
            """;

    private final JdbcTemplate jdbcTemplate;

    public DocumentChunkRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Chèn hàng loạt các chunk đã tạo vector embedding vào {@code document_chunks}.
     */
    public int insertChunks(
            UUID documentId,
            UUID versionId,
            List<DocumentChunkDraft> chunks,
            List<float[]> embeddings
    ) {
        if (chunks == null || chunks.isEmpty()) {
            return 0;
        }
        if (embeddings == null || embeddings.size() != chunks.size()) {
            throw new IllegalArgumentException("Số lượng vector embedding phải khớp với số lượng chunk.");
        }

        int[] counts = jdbcTemplate.batchUpdate(INSERT_CHUNK_SQL, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                DocumentChunkDraft chunk = chunks.get(i);
                float[] vector = embeddings.get(i);

                ps.setObject(1, UUID.randomUUID());
                ps.setObject(2, documentId);
                ps.setObject(3, versionId);
                ps.setInt(4, chunk.chunkIndex());
                ps.setInt(5, Math.max(1, chunk.pageNumber()));
                if (chunk.sectionTitle() == null || chunk.sectionTitle().isBlank()) {
                    ps.setNull(6, Types.VARCHAR);
                } else {
                    String title = chunk.sectionTitle().trim();
                    ps.setString(6, title.length() > 255 ? title.substring(0, 255) : title);
                }
                ps.setString(7, chunk.content());
                ps.setString(8, toPgVectorLiteral(vector));
            }

            @Override
            public int getBatchSize() {
                return chunks.size();
            }
        });

        return counts.length;
    }

    /**
     * Đếm số chunk đang tồn tại của một phiên bản tài liệu.
     */
    public int countByVersionId(UUID versionId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_chunks WHERE version_id = ?",
                Integer.class,
                versionId
        );
        return count == null ? 0 : count;
    }

    /** Chuyển mảng float sang chuỗi literal {@code [v1,v2,...]} chuẩn của pgvector. */
    private String toPgVectorLiteral(float[] vector) {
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
