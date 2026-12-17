package com.pulsewiki.idp.service;

import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.enums.AllowedFileType;
import com.pulsewiki.idp.dto.response.ExtractedDocumentText;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Kiểm thử đơn vị cho TextExtractorService (PDFBox, Apache POI DOCX, Markdown/TXT & OCR flag) — KAN-28.
 */
class TextExtractorServiceTest {

    private TextExtractorService textExtractorService;

    @BeforeEach
    void setUp() {
        textExtractorService = new TextExtractorService();
    }

    @Test
    void extract_shouldExtractPdfTextPageByPage() throws IOException {
        byte[] pdfBytes = createPdfWithPages(
                "Page 1: Onboarding policy",
                "Page 2: Reimbursement rules"
        );

        ExtractedDocumentText result = textExtractorService.extract(AllowedFileType.PDF, pdfBytes);

        assertThat(result.pageCount()).isEqualTo(2);
        assertThat(result.requiresOcr()).isFalse();
        assertThat(result.pages()).hasSize(2);
        assertThat(result.pages().get(0).pageNumber()).isEqualTo(1);
        assertThat(result.pages().get(0).text()).contains("Onboarding policy");
        assertThat(result.pages().get(1).pageNumber()).isEqualTo(2);
        assertThat(result.pages().get(1).text()).contains("Reimbursement rules");
        assertThat(result.combinedText()).contains("Onboarding policy").contains("Reimbursement rules");
    }

    @Test
    void extract_shouldRejectPdfOver20PagesWith400BadRequest() throws IOException {
        String[] pages = new String[21];
        for (int i = 0; i < 21; i++) {
            pages[i] = "Page " + (i + 1);
        }
        byte[] pdfBytes = createPdfWithPages(pages);

        assertThatThrownBy(() -> textExtractorService.extract(AllowedFileType.PDF, pdfBytes))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                });
    }

    @Test
    void extract_shouldFlagScannedPdfWithoutTextAsRequiresOcr() throws IOException {
        byte[] emptyTextPdf = createPdfWithPages("");

        ExtractedDocumentText result = textExtractorService.extract(AllowedFileType.PDF, emptyTextPdf);

        assertThat(result.requiresOcr()).isTrue();
        assertThat(result.pageCount()).isEqualTo(1);
    }

    @Test
    void extract_shouldExtractDocxParagraphsAndHeadings() throws IOException {
        byte[] docxBytes;
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            XWPFParagraph heading = doc.createParagraph();
            heading.setStyle("Heading1");
            XWPFRun hRun = heading.createRun();
            hRun.setText("Quy định Nghỉ phép");

            XWPFParagraph body = doc.createParagraph();
            XWPFRun bRun = body.createRun();
            bRun.setText("Nhân viên chính thức được hưởng 12 ngày phép năm.");

            doc.write(baos);
            docxBytes = baos.toByteArray();
        }

        ExtractedDocumentText result = textExtractorService.extract(AllowedFileType.DOCX, docxBytes);

        assertThat(result.requiresOcr()).isFalse();
        assertThat(result.combinedText()).contains("# Quy định Nghỉ phép");
        assertThat(result.combinedText()).contains("12 ngày phép năm");
    }

    @Test
    void extract_shouldMarkImageFilesAsRequiresOcr() {
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

        ExtractedDocumentText result = textExtractorService.extract(AllowedFileType.PNG, pngBytes);

        assertThat(result.requiresOcr()).isTrue();
        assertThat(result.pageCount()).isEqualTo(1);
        assertThat(result.combinedText()).isEmpty();
    }

    @Test
    void extract_shouldExtractUtf8MarkdownCleanly() {
        byte[] mdBytes = "# Tiêu đề\r\nNội dung tiếng Việt có dấu.".getBytes(StandardCharsets.UTF_8);

        ExtractedDocumentText result = textExtractorService.extract(AllowedFileType.MD, mdBytes);

        assertThat(result.requiresOcr()).isFalse();
        assertThat(result.combinedText()).isEqualTo("# Tiêu đề\nNội dung tiếng Việt có dấu.");
    }

    private byte[] createPdfWithPages(String... pageTexts) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String text : pageTexts) {
                PDPage page = new PDPage();
                doc.addPage(page);
                if (text != null && !text.isBlank()) {
                    try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                        cs.beginText();
                        cs.setFont(font, 12);
                        cs.newLineAtOffset(50, 700);
                        cs.showText(text);
                        cs.endText();
                    }
                }
            }
            doc.save(baos);
            return baos.toByteArray();
        }
    }
}
