package com.pulsewiki.quality.service;

import com.pulsewiki.idp.service.DocumentIndexingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test cho {@link ReviewReminderJob} (KAN-44, UC-18):
 * 1. Kích hoạt tài liệu {@code SCHEDULED} đến ngày hiệu lực → {@code VERIFIED} + re-index.
 * 2. Lưu trữ tài liệu quá hạn ({@code expiry_date < CURRENT_DATE}) → {@code ARCHIVED}, hủy Proposal {@code PENDING},
 *    xóa {@code document_chunks} và gửi thông báo.
 * 3. Nhắc rà soát tài liệu quá hạn ({@code next_review_at < NOW()}) → {@code NEEDS_REVIEW} + thông báo.
 */
@ExtendWith(MockitoExtension.class)
class ReviewReminderJobTest {

    @Mock
    private JdbcTemplate jdbcTemplate;
    @Mock
    private DocumentIndexingService documentIndexingService;

    private ReviewReminderJob job;

    @BeforeEach
    void setUp() {
        job = new ReviewReminderJob(jdbcTemplate, documentIndexingService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void runDailyLifecycleSweep_shouldActivateScheduledArchiveExpiredAndRemindOverdueReview() {
        UUID orgId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID scheduledDocId = UUID.randomUUID();
        UUID scheduledVerId = UUID.randomUUID();
        UUID expiredDocId = UUID.randomUUID();
        UUID reviewDocId = UUID.randomUUID();

        when(jdbcTemplate.query(contains("status = 'SCHEDULED'"), any(RowMapper.class)))
                .thenReturn(List.of(new ReviewReminderJob.ScheduledDocRow(
                        scheduledDocId, scheduledVerId, true, 90, "Nội dung hẹn ngày"
                )));
        when(jdbcTemplate.query(contains("expiry_date < CURRENT_DATE"), any(RowMapper.class)))
                .thenReturn(List.of(new ReviewReminderJob.DocOwnerRow(
                        expiredDocId, orgId, ownerId, "Quy định hết hạn"
                )));
        when(jdbcTemplate.query(contains("next_review_at < NOW()"), any(RowMapper.class)))
                .thenReturn(List.of(new ReviewReminderJob.DocOwnerRow(
                        reviewDocId, orgId, ownerId, "SOP cần rà soát"
                )));

        job.runDailyLifecycleSweep();

        // 1. SCHEDULED -> VERIFIED + indexOutsideTx
        verify(jdbcTemplate).update(contains("SET status = 'VERIFIED'"), eq(90), eq("PENDING"), eq(scheduledDocId));
        verify(documentIndexingService).indexOutsideTx(scheduledDocId, scheduledVerId, "Nội dung hẹn ngày");

        // 2. EXPIRED -> ARCHIVED + cancel proposals + delete chunks + notify
        verify(jdbcTemplate).update(contains("SET status = 'ARCHIVED'"), eq(expiredDocId));
        verify(jdbcTemplate).update(contains("SET status = 'CANCELLED'"), eq(expiredDocId));
        verify(jdbcTemplate).update(contains("DELETE FROM document_chunks"), eq(expiredDocId));
        verify(jdbcTemplate).update(contains("INSERT INTO notifications"), eq(orgId), eq(ownerId), eq("DOC_EXPIRED"), anyString(), eq(expiredDocId));

        // 3. OVERDUE REVIEW -> NEEDS_REVIEW + notify
        verify(jdbcTemplate).update(contains("SET status = 'NEEDS_REVIEW'"), eq(reviewDocId));
        verify(jdbcTemplate).update(contains("INSERT INTO notifications"), eq(orgId), eq(ownerId), eq("REVIEW_REMINDER"), anyString(), eq(reviewDocId));
    }
}
