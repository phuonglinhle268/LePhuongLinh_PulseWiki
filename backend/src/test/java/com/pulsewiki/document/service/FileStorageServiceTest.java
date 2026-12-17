package com.pulsewiki.document.service;

import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.config.StorageProperties;
import com.pulsewiki.document.dto.response.StoredFileResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Kiểm thử đơn vị cho FileStorageService: lưu bằng UUID key, cô lập theo orgId
 * và chống tấn công Path Traversal (KAN-23 / Quy tắc bất biến #8).
 */
class FileStorageServiceTest {

    @TempDir
    Path tempStorageDir;

    private FileStorageService fileStorageService;

    @BeforeEach
    void setUp() {
        StorageProperties props = new StorageProperties("local", tempStorageDir.toString());
        fileStorageService = new FileStorageService(props, new FileValidationService());
    }

    @Test
    void store_shouldGenerateUuidKeyInsteadOfClientFilenameAndReadBackBytes() throws Exception {
        UUID orgId = UUID.fromString("22222222-2222-2222-2222-222222222201");
        byte[] content = "%PDF-1.7\nNội dung tài liệu test\n%%EOF".getBytes(StandardCharsets.UTF_8);

        // Tên file cố tình chứa ký tự điều hướng đường dẫn ../../ để kiểm tra làm sạch
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "../../etc/passwd/../../../tai-lieu-mat.pdf",
                "application/pdf",
                content
        );

        StoredFileResult stored = fileStorageService.store(orgId, file);

        assertThat(stored.storageKey()).startsWith(orgId + "/");
        assertThat(stored.storageKey()).endsWith(".pdf");
        assertThat(stored.storageKey()).doesNotContain("..");
        assertThat(stored.storageKey()).doesNotContain("tai-lieu-mat");
        assertThat(stored.originalFilename()).isEqualTo("tai-lieu-mat.pdf");
        assertThat(stored.sha256Hash()).hasSize(64);

        // Đảm bảo file thực tế nằm bên trong thư mục gốc tempStorageDir
        Path savedFile = tempStorageDir.resolve(stored.storageKey()).normalize();
        assertThat(savedFile.startsWith(tempStorageDir.normalize())).isTrue();
        assertThat(Files.exists(savedFile)).isTrue();
        assertThat(fileStorageService.readBytes(stored.storageKey())).isEqualTo(content);

        // Xóa file khi dọn dẹp phiên bản / rollback
        fileStorageService.deleteIfExists(stored.storageKey());
        assertThat(Files.exists(savedFile)).isFalse();
    }

    @Test
    void readBytes_shouldBlockPathTraversalAttemptsWith400BadRequest() {
        assertThatThrownBy(() -> fileStorageService.readBytes("../application.yml"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                });

        assertThatThrownBy(() -> fileStorageService.readBytes("org/../../secret.txt"))
                .isInstanceOf(ApiException.class);

        assertThatThrownBy(() -> fileStorageService.readBytes("C:\\Windows\\System32\\drivers\\etc\\hosts"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void readBytes_shouldReturn404WhenValidStorageKeyDoesNotExist() {
        String missingKey = "22222222-2222-2222-2222-222222222201/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa.pdf";

        assertThatThrownBy(() -> fileStorageService.readBytes(missingKey))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(apiEx.getErrorCode()).isEqualTo("RESOURCE_NOT_FOUND");
                });
    }
}
