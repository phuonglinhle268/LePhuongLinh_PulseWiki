package com.pulsewiki.idp.service;

import com.pulsewiki.idp.dto.response.DocumentChunkDraft;
import com.pulsewiki.idp.dto.response.ExtractedPage;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dịch vụ chia nhỏ văn bản thành các đoạn trích (chunks) phục vụ Hybrid Search (FTS + pgvector):
 * - Giữ chính xác số trang (`pageNumber`) và tiêu đề mục Markdown gần nhất (`sectionTitle`).
 * - Hỗ trợ vùng giao thoa (`overlap`) giữa các chunk liên tiếp trong cùng mục để không đứt mạch ngữ nghĩa.
 * - Cắt tại ranh giới câu / khoảng trắng, không cắt ngang từ tiếng Việt (KAN-28).
 */
@Service
public class ChunkingService {

    public static final int DEFAULT_MAX_CHUNK_CHARS = 900;
    public static final int DEFAULT_OVERLAP_CHARS = 150;

    private static final Pattern HEADING_PATTERN = Pattern.compile("^#{1,6}\\s+(.+)$");

    /**
     * Chia danh sách trang văn bản thành các chunks với cấu hình kích thước mặc định.
     */
    public List<DocumentChunkDraft> chunkPages(List<ExtractedPage> pages) {
        return chunkPages(pages, DEFAULT_MAX_CHUNK_CHARS, DEFAULT_OVERLAP_CHARS);
    }

    /**
     * Chia danh sách trang văn bản theo giới hạn ký tự {@code maxChunkChars} và độ giao thoa {@code overlapChars}.
     */
    public List<DocumentChunkDraft> chunkPages(
            List<ExtractedPage> pages,
            int maxChunkChars,
            int overlapChars
    ) {
        if (pages == null || pages.isEmpty()) {
            return List.of();
        }

        int safeMaxChars = Math.max(120, maxChunkChars);
        int safeOverlap = Math.max(0, Math.min(overlapChars, safeMaxChars / 2));

        List<DocumentChunkDraft> result = new ArrayList<>();
        int chunkIndex = 0;
        String activeSection = null;

        for (ExtractedPage page : pages) {
            if (page.text() == null || page.text().isBlank()) {
                continue;
            }

            // Nhóm nội dung trong trang theo từng tiêu đề mục (# / ## / ###)
            List<SectionBlock> blocks = splitIntoSectionBlocks(page.text(), activeSection);
            for (SectionBlock block : blocks) {
                activeSection = block.sectionTitle();
                String body = block.body().trim();
                if (body.isEmpty()) {
                    if (activeSection != null && !activeSection.isBlank()) {
                        body = activeSection;
                    } else {
                        continue;
                    }
                }

                List<String> slices = splitWithOverlap(body, safeMaxChars, safeOverlap);
                for (String slice : slices) {
                    result.add(new DocumentChunkDraft(
                            chunkIndex++,
                            Math.max(1, page.pageNumber()),
                            activeSection,
                            slice
                    ));
                }
            }
        }

        return result;
    }

    private List<SectionBlock> splitIntoSectionBlocks(String pageText, String initialSection) {
        List<SectionBlock> blocks = new ArrayList<>();
        String currentSection = initialSection;
        StringBuilder currentBody = new StringBuilder();

        String[] lines = pageText.split("\n");
        for (String line : lines) {
            Matcher matcher = HEADING_PATTERN.matcher(line.trim());
            if (matcher.matches()) {
                if (!currentBody.toString().isBlank()) {
                    blocks.add(new SectionBlock(currentSection, currentBody.toString()));
                    currentBody.setLength(0);
                }
                currentSection = matcher.group(1).trim();
            } else {
                if (!currentBody.isEmpty()) {
                    currentBody.append("\n");
                }
                currentBody.append(line);
            }
        }

        if (!currentBody.toString().isBlank()) {
            blocks.add(new SectionBlock(currentSection, currentBody.toString()));
        } else if (blocks.isEmpty() && currentSection != null && !currentSection.isBlank()) {
            blocks.add(new SectionBlock(currentSection, currentSection));
        }
        return blocks;
    }

    private List<String> splitWithOverlap(String text, int maxChars, int overlapChars) {
        if (text.length() <= maxChars) {
            return List.of(text);
        }

        List<String> slices = new ArrayList<>();
        int start = 0;
        int len = text.length();

        while (start < len) {
            int rawEnd = Math.min(len, start + maxChars);
            int end = rawEnd == len ? len : findBestBreakPoint(text, start, rawEnd);
            if (end <= start) {
                end = rawEnd;
            }

            String chunk = text.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                slices.add(chunk);
            }

            if (end >= len) {
                break;
            }

            // Lùi lại một đoạn overlapChars và căn về đầu từ để không cắt đứt từ tiếng Việt
            int nextStart = Math.max(start + 1, end - overlapChars);
            nextStart = alignToWordStart(text, nextStart, end);
            start = nextStart;
        }

        return slices;
    }

    private int findBestBreakPoint(String text, int start, int maxEnd) {
        int minSearch = start + (maxEnd - start) / 2;
        for (int i = maxEnd; i > minSearch; i--) {
            char c = text.charAt(i - 1);
            if (c == '\n' || c == '.' || c == '!' || c == '?') {
                return i;
            }
        }
        for (int i = maxEnd; i > minSearch; i--) {
            if (Character.isWhitespace(text.charAt(i - 1))) {
                return i;
            }
        }
        return maxEnd;
    }

    private int alignToWordStart(String text, int candidate, int limit) {
        int idx = candidate;
        if (idx > 0 && !Character.isWhitespace(text.charAt(idx - 1))) {
            while (idx < limit && !Character.isWhitespace(text.charAt(idx))) {
                idx++;
            }
            while (idx < limit && Character.isWhitespace(text.charAt(idx))) {
                idx++;
            }
        }
        return idx < limit ? idx : candidate;
    }

    private record SectionBlock(String sectionTitle, String body) {
    }
}
