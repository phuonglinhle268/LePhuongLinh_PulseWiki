package com.pulsewiki.quality.service;

import com.pulsewiki.idp.service.DocumentIndexingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Tác vụ định kỳ hằng ngày ({@code 01:00 Asia/Ho_Chi_Minh}) quản lý vòng đời hiệu lực &amp; nhắc rà soát (`UC-18`, `KAN-44`):
 * <ol>
 *   <li>Kích hoạt tài liệu {@code SCHEDULED} đến ngày hiệu lực ({@code effective_date <= CURRENT_DATE}) → {@code VERIFIED} + re-index.</li>
 *   <li>Lưu trữ tài liệu hết hạn ({@code expiry_date < CURRENT_DATE}) → {@code ARCHIVED}, hủy Proposal {@code PENDING}, xóa chunks &amp; thông báo.</li>
 *   <li>Nhắc rà soát tài liệu quá hạn ({@code next_review_at < NOW()}) → {@code NEEDS_REVIEW} &amp; thông báo {@code Doc Owner}.</li>
 * </ol>
 */
@Service
public class ReviewReminderJob {

    private static final Logger log = LoggerFactory.getLogger(ReviewReminderJob.class);

    private final JdbcTemplate jdbcTemplate;
    private final DocumentIndexingService documentIndexingService;

    public ReviewReminderJob(
            JdbcTemplate jdbcTemplate,
            DocumentIndexingService documentIndexingService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.documentIndexingService = documentIndexingService;
    }

    @Scheduled(cron = "0 0 1 * * *", zone = "Asia/Ho_Chi_Minh")
    public void scheduledDailySweep() {
        runDailyLifecycleSweep();
    }

    /**
     * Thực thi quét vòng đời tài liệu (tách DB update và gọi Indexing AI ngoài transaction theo {@code BR-CONS-01}).
     */
    public void runDailyLifecycleSweep() {
        activateScheduledDocuments();
        archiveExpiredDocuments();
        flagOverdueReviewDocuments();
    }

    private void activateScheduledDocuments() {
        List<ScheduledDocRow> scheduled = jdbcTemplate.query(
                """
                SELECT d.id, d.current_version_id, d.ai_indexable, d.review_cycle_days,
                       COALESCE(dv.content_markdown, '') AS content_markdown
                FROM documents d
                LEFT JOIN document_versions dv ON dv.id = d.current_version_id
                WHERE d.status = 'SCHEDULED'
                  AND d.deleted_at IS NULL
                  AND d.effective_date IS NOT NULL
                  AND d.effective_date <= CURRENT_DATE
                """,
                (rs, rowNum) -> new ScheduledDocRow(
                        UUID.fromString(rs.getString("id")),
                        rs.getString("current_version_id") == null ? null : UUID.fromString(rs.getString("current_version_id")),
                        rs.getBoolean("ai_indexable"),
                        rs.getInt("review_cycle_days"),
                        rs.getString("content_markdown")
                )
        );

        for (ScheduledDocRow doc : scheduled) {
            String nextIndexStatus = doc.aiIndexable() ? "PENDING" : "SKIPPED";
            jdbcTemplate.update(
                    """
                    UPDATE documents
                    SET status = 'VERIFIED',
                        verified_at = NOW(),
                        next_review_at = NOW() + (? || ' days')::interval,
                        index_status = ?,
                        updated_at = NOW()
                    WHERE id = ?
                    """,
                    doc.reviewCycleDays(),
                    nextIndexStatus,
                    doc.id()
            );
            if (doc.aiIndexable() && doc.currentVersionId() != null) {
                try {
                    documentIndexingService.indexOutsideTx(doc.id(), doc.currentVersionId(), doc.contentMarkdown());
                } catch (Exception ex) {
                    log.warn("Không thể lập chỉ mục tài liệu hẹn ngày {}: {}", doc.id(), ex.getClass().getSimpleName());
                }
            }
        }
    }

    private void archiveExpiredDocuments() {
        List<DocOwnerRow> expired = jdbcTemplate.query(
                """
                SELECT id, org_id, owner_id, title
                FROM documents
                WHERE expiry_date IS NOT NULL
                  AND expiry_date < CURRENT_DATE
                  AND deleted_at IS NULL
                  AND status IN ('VERIFIED', 'NEEDS_REVIEW', 'CONFLICT')
                """,
                (rs, rowNum) -> new DocOwnerRow(
                        UUID.fromString(rs.getString("id")),
                        UUID.fromString(rs.getString("org_id")),
                        UUID.fromString(rs.getString("owner_id")),
                        rs.getString("title")
                )
        );

        for (DocOwnerRow doc : expired) {
            jdbcTemplate.update("UPDATE documents SET status = 'ARCHIVED', updated_at = NOW() WHERE id = ?", doc.id());
            jdbcTemplate.update("UPDATE change_proposals SET status = 'CANCELLED' WHERE document_id = ? AND status = 'PENDING'", doc.id());
            jdbcTemplate.update("DELETE FROM document_chunks WHERE document_id = ?", doc.id());
            jdbcTemplate.update(
                    "INSERT INTO notifications (org_id, recipient_id, type, title, target_id) VALUES (?, ?, ?, ?, ?)",
                    doc.orgId(),
                    doc.ownerId(),
                    "DOC_EXPIRED",
                    "Tài liệu đã hết hiệu lực và được lưu trữ tự động: " + doc.title(),
                    doc.id()
            );
        }
    }

    private void flagOverdueReviewDocuments() {
        List<DocOwnerRow> overdue = jdbcTemplate.query(
                """
                SELECT id, org_id, owner_id, title
                FROM documents
                WHERE status = 'VERIFIED'
                  AND deleted_at IS NULL
                  AND next_review_at IS NOT NULL
                  AND next_review_at < NOW()
                """,
                (rs, rowNum) -> new DocOwnerRow(
                        UUID.fromString(rs.getString("id")),
                        UUID.fromString(rs.getString("org_id")),
                        UUID.fromString(rs.getString("owner_id")),
                        rs.getString("title")
                )
        );

        for (DocOwnerRow doc : overdue) {
            jdbcTemplate.update("UPDATE documents SET status = 'NEEDS_REVIEW', updated_at = NOW() WHERE id = ?", doc.id());
            jdbcTemplate.update(
                    "INSERT INTO notifications (org_id, recipient_id, type, title, target_id) VALUES (?, ?, ?, ?, ?)",
                    doc.orgId(),
                    doc.ownerId(),
                    "REVIEW_REMINDER",
                    "Tài liệu đến hạn rà soát định kỳ: " + doc.title(),
                    doc.id()
            );
        }
    }

    record ScheduledDocRow(UUID id, UUID currentVersionId, boolean aiIndexable, int reviewCycleDays, String contentMarkdown) {
    }

    record DocOwnerRow(UUID id, UUID orgId, UUID ownerId, String title) {
    }
}
