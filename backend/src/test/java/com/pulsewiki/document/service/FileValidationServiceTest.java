package com.pulsewiki.document.service;

import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.response.ValidatedFileMetadata;
import com.pulsewiki.document.model.enums.AllowedFileType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Kiểm thử đơn vị cho bộ kiểm tra Magic Bytes, dung lượng <= 10MB và tính SHA-256 (KAN-23).
 */
class FileValidationServiceTest {

    private FileValidationService fileValidationService;

    @BeforeEach
    void setUp() {
        fileValidationService = new FileValidationService();
    }

    @Test
    void validate_shouldAcceptGenuinePdfAndComputeSha256() {
        byte[] pdfBytes = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF".getBytes(StandardCharsets.US_ASCII);

        ValidatedFileMetadata result = fileValidationService.validate("quy-trinh-nghi-phep.pdf", pdfBytes);

        assertThat(result.fileType()).isEqualTo(AllowedFileType.PDF);
        assertThat(result.mimeType()).isEqualTo("application/pdf");
        assertThat(result.extension()).isEqualTo("pdf");
        assertThat(result.sizeBytes()).isEqualTo(pdfBytes.length);
        assertThat(result.sha256Hash()).hasSize(64);
    }

    @Test
    void validate_shouldAcceptGenuineDocxZipContainingWordDocument() throws IOException {
        byte[] docxBytes = buildMinimalDocxBytes();

        ValidatedFileMetadata result = fileValidationService.validate("huong-dan.docx", docxBytes);

        assertThat(result.fileType()).isEqualTo(AllowedFileType.DOCX);
        assertThat(result.mimeType())
                .isEqualTo("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    }

    @Test
    void validate_shouldAcceptPngAndJpegImages() {
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x01};
        byte[] jpgBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};

        assertThat(fileValidationService.validate("scan.png", pngBytes).fileType()).isEqualTo(AllowedFileType.PNG);
        assertThat(fileValidationService.validate("scan.jpg", jpgBytes).fileType()).isEqualTo(AllowedFileType.JPG);
    }

    @Test
    void validate_shouldAcceptValidUtf8MarkdownAndTxt() {
        byte[] mdBytes = "# Quy trình nội bộ\n- Bước 1: Gửi đề xuất.".getBytes(StandardCharsets.UTF_8);

        ValidatedFileMetadata result = fileValidationService.validate("sop.md", mdBytes);

        assertThat(result.fileType()).isEqualTo(AllowedFileType.MD);
        assertThat(result.mimeType()).isEqualTo("text/markdown");
    }

    @Test
    void validate_shouldRejectExeRenamedAsPdfWith415UnsupportedFileType() {
        // Giả mạo file thực thi Windows (MZ header) đổi đuôi thành .pdf
        byte[] fakePdf = new byte[]{0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00, 0x00, 0x00};

        assertThatThrownBy(() -> fileValidationService.validate("malware.pdf", fakePdf))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
                    assertThat(apiEx.getErrorCode()).isEqualTo("UNSUPPORTED_FILE_TYPE");
                });
    }

    @Test
    void validate_shouldRejectPlainZipRenamedAsDocxWith415UnsupportedFileType() throws IOException {
        // File ZIP thông thường không chứa cấu trúc OOXML word/document.xml
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("random.txt"));
            zos.write("hello".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        assertThatThrownBy(() -> fileValidationService.validate("fake.docx", baos.toByteArray()))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
                    assertThat(apiEx.getErrorCode()).isEqualTo("UNSUPPORTED_FILE_TYPE");
                });
    }

    @Test
    void validate_shouldRejectBinaryDisguisedAsTxtWith415UnsupportedFileType() {
        byte[] binaryAsTxt = new byte[]{0x4D, 0x5A, 0x00, 0x01, 0x02};

        assertThatThrownBy(() -> fileValidationService.validate("notes.txt", binaryAsTxt))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
                    assertThat(apiEx.getErrorCode()).isEqualTo("UNSUPPORTED_FILE_TYPE");
                });
    }

    @Test
    void validate_shouldRejectFileOver10MbWith413FileTooLarge() {
        byte[] oversized = new byte[10 * 1024 * 1024 + 1];

        assertThatThrownBy(() -> fileValidationService.validate("huge.pdf", oversized))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
                    assertThat(apiEx.getErrorCode()).isEqualTo("FILE_TOO_LARGE");
                });
    }

    @Test
    void validate_shouldRejectEmptyFileWith400BadRequest() {
        assertThatThrownBy(() -> fileValidationService.validate("empty.txt", new byte[0]))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiEx.getErrorCode()).isEqualTo("BAD_REQUEST");
                });
    }

    private byte[] buildMinimalDocxBytes() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zos.write("<Types></Types>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("word/document.xml"));
            zos.write("<w:document></w:document>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return baos.toByteArray();
    }
}
