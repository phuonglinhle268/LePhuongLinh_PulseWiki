package com.pulsewiki.idp.service;

import com.pulsewiki.idp.dto.response.DocumentChunkDraft;
import com.pulsewiki.idp.dto.response.ExtractedPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Kiểm thử đơn vị cho ChunkingService: tách đoạn có overlap, giữ đúng số trang và tiêu đề mục (KAN-28).
 */
class ChunkingServiceTest {

    private ChunkingService chunkingService;

    @BeforeEach
    void setUp() {
        chunkingService = new ChunkingService();
    }

    @Test
    void chunkPages_shouldPreservePageNumbersAndSectionTitles() {
        List<ExtractedPage> pages = List.of(
                new ExtractedPage(1, "# Chính sách Công tác phí\n\n## Mức lưu trú\nTối đa 1.500.000 VNĐ/đêm tại Hà Nội."),
                new ExtractedPage(2, "## Thời hạn hoàn ứng\nNộp chứng từ trong vòng 07 ngày làm việc sau chuyến đi.")
        );

        List<DocumentChunkDraft> chunks = chunkingService.chunkPages(pages);

        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(0).chunkIndex()).isZero();
        assertThat(chunks.get(0).pageNumber()).isEqualTo(1);
        assertThat(chunks.get(0).sectionTitle()).isEqualTo("Mức lưu trú");

        assertThat(chunks.get(1).chunkIndex()).isEqualTo(1);
        assertThat(chunks.get(1).pageNumber()).isEqualTo(2);
        assertThat(chunks.get(1).sectionTitle()).isEqualTo("Thời hạn hoàn ứng");
    }

    @Test
    void chunkPages_shouldSplitLongSectionsWithOverlapAtWordBoundaries() {
        StringBuilder longSection = new StringBuilder("# Quy chế Bảo mật\n\n");
        for (int i = 1; i <= 45; i++) {
            longSection.append("Câu số ").append(i)
                    .append(" quy định nhân viên phải bảo vệ thông tin nội bộ và không chia sẻ ra ngoài công ty. ");
        }

        List<DocumentChunkDraft> chunks = chunkingService.chunkPages(
                List.of(new ExtractedPage(1, longSection.toString())),
                500,
                100
        );

        assertThat(chunks.size()).isGreaterThan(3);
        for (int i = 0; i < chunks.size(); i++) {
            assertThat(chunks.get(i).chunkIndex()).isEqualTo(i);
            assertThat(chunks.get(i).sectionTitle()).isEqualTo("Quy chế Bảo mật");
            assertThat(chunks.get(i).content().length()).isLessThanOrEqualTo(550);
        }

        // Kiểm tra phần cuối chunk 0 có giao thoa (overlap) với phần đầu chunk 1
        String tailOfFirst = chunks.get(0).content().substring(Math.max(0, chunks.get(0).content().length() - 60));
        assertThat(chunks.get(1).content()).contains(tailOfFirst.trim());
    }

    @Test
    void chunkPages_shouldSkipBlankPagesAndReturnEmptyListForBlankInput() {
        assertThat(chunkingService.chunkPages(List.of())).isEmpty();
        assertThat(chunkingService.chunkPages(List.of(new ExtractedPage(1, "   \n  ")))).isEmpty();
    }
}
