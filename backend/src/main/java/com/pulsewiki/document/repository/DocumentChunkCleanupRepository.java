package com.pulsewiki.document.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Kho thao tác xóa sạch {@code document_chunks} khi lưu trữ (Archive), tắt {@code ai_indexable}
 * hoặc xóa mềm (Soft Delete) tài liệu để đảm bảo không rò rỉ trong RAG (BR-M2-01 / KAN-25).
 */
@Repository
public class DocumentChunkCleanupRepository {

    private final JdbcTemplate jdbcTemplate;

    public DocumentChunkCleanupRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Xóa toàn bộ các đoạn trích (chunks) của một tài liệu khỏi chỉ mục tìm kiếm. */
    public int deleteByDocumentId(UUID documentId) {
        return jdbcTemplate.update("DELETE FROM document_chunks WHERE document_id = ?", documentId);
    }
}
