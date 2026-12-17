package com.pulsewiki.idp.service;

import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.enums.AllowedFileType;
import com.pulsewiki.idp.dto.response.ExtractedDocumentText;
import com.pulsewiki.idp.dto.response.ExtractedPage;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Dịch vụ trích xuất văn bản cục bộ cho các định dạng văn bản (PDFBox, Apache POI DOCX, TXT/MD)
 * và đánh dấu {@code requiresOcr = true} đối với ảnh scan hoặc PDF scan không có lớp text (KAN-28 / SRS §4.3).
 */
@Service
public class TextExtractorService {

    /** Giới hạn số trang tối đa cho mỗi tài liệu tải lên ở P0 (SRS §4.3). */
    public static final int MAX_PDF_PAGES = 20;

    /** Ngưỡng ký tự tối thiểu để coi PDF có sẵn lớp text thay vì PDF scan ảnh. */
    private static final int MIN_PDF_TEXT_CHARS = 15;

    /**
     * Trích xuất văn bản theo đúng định dạng thật đã kiểm tra qua Magic Bytes.
     */
    public ExtractedDocumentText extract(AllowedFileType fileType, byte[] content) {
        if (fileType == null || content == null || content.length == 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Thiếu dữ liệu tệp để trích xuất văn bản."
            );
        }

        return switch (fileType) {
            case PDF -> extractPdf(content);
            case DOCX -> extractDocx(content);
            case TXT, MD -> extractPlainText(content);
            case PNG, JPG -> new ExtractedDocumentText(1, true, List.of(), "");
        };
    }

    private ExtractedDocumentText extractPdf(byte[] content) {
        try (PDDocument document = Loader.loadPDF(content)) {
            int pageCount = document.getNumberOfPages();
            if (pageCount > MAX_PDF_PAGES) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "BAD_REQUEST",
                        "Tài liệu PDF vượt quá giới hạn tối đa " + MAX_PDF_PAGES + " trang (hiện có " + pageCount + " trang)."
                );
            }

            PDFTextStripper stripper = new PDFTextStripper();
            List<ExtractedPage> pages = new ArrayList<>(pageCount);
            StringBuilder combined = new StringBuilder();
            int nonWhitespaceCount = 0;

            for (int pageNum = 1; pageNum <= pageCount; pageNum++) {
                stripper.setStartPage(pageNum);
                stripper.setEndPage(pageNum);
                String normalized = normalizeLineEndings(stripper.getText(document)).trim();
                pages.add(new ExtractedPage(pageNum, normalized));

                if (!normalized.isEmpty()) {
                    if (!combined.isEmpty()) {
                        combined.append("\n\n");
                    }
                    combined.append(normalized);
                    nonWhitespaceCount += normalized.replaceAll("\\s+", "").length();
                }
            }

            boolean requiresOcr = nonWhitespaceCount < MIN_PDF_TEXT_CHARS;
            return new ExtractedDocumentText(
                    pageCount,
                    requiresOcr,
                    requiresOcr ? List.of() : pages,
                    requiresOcr ? "" : combined.toString()
            );
        } catch (ApiException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Không thể đọc nội dung tệp PDF (tệp có thể bị hỏng hoặc được mã hóa mật khẩu)."
            );
        }
    }

    private ExtractedDocumentText extractDocx(byte[] content) {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(content))) {
            StringBuilder sb = new StringBuilder();

            for (XWPFParagraph paragraph : doc.getParagraphs()) {
                String text = paragraph.getText() == null ? "" : paragraph.getText().trim();
                if (text.isEmpty()) {
                    continue;
                }
                String headingPrefix = mapDocxHeadingPrefix(paragraph.getStyle());
                if (!sb.isEmpty()) {
                    sb.append("\n\n");
                }
                sb.append(headingPrefix).append(text);
            }

            // Trích xuất thêm nội dung bảng biểu (nếu có) theo dạng hàng Markdown dễ đọc cho AI
            for (XWPFTable table : doc.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    String rowText = row.getTableCells().stream()
                            .map(XWPFTableCell::getText)
                            .map(cell -> cell == null ? "" : cell.trim().replaceAll("\\s+", " "))
                            .collect(Collectors.joining(" | "));
                    if (!rowText.replace("|", "").trim().isEmpty()) {
                        if (!sb.isEmpty()) {
                            sb.append("\n");
                        }
                        sb.append("| ").append(rowText).append(" |");
                    }
                }
            }

            String text = normalizeLineEndings(sb.toString()).trim();
            boolean requiresOcr = text.replaceAll("\\s+", "").length() < MIN_PDF_TEXT_CHARS;
            List<ExtractedPage> pages = requiresOcr ? List.of() : List.of(new ExtractedPage(1, text));
            return new ExtractedDocumentText(1, requiresOcr, pages, requiresOcr ? "" : text);
        } catch (IOException ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Không thể đọc nội dung tệp DOCX."
            );
        }
    }

    private ExtractedDocumentText extractPlainText(byte[] content) {
        String text = normalizeLineEndings(new String(content, StandardCharsets.UTF_8)).trim();
        List<ExtractedPage> pages = text.isEmpty() ? List.of() : List.of(new ExtractedPage(1, text));
        return new ExtractedDocumentText(1, false, pages, text);
    }

    private String mapDocxHeadingPrefix(String style) {
        if (style == null) {
            return "";
        }
        String lower = style.toLowerCase(Locale.ROOT);
        if (lower.contains("heading1") || lower.equals("title")) {
            return "# ";
        }
        if (lower.contains("heading2")) {
            return "## ";
        }
        if (lower.contains("heading3")) {
            return "### ";
        }
        return "";
    }

    private String normalizeLineEndings(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\r\n", "\n").replace("\r", "\n");
    }
}
