package com.pulsewiki.document.service;

import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.config.StorageProperties;
import com.pulsewiki.document.dto.response.StoredFileResult;
import com.pulsewiki.document.dto.response.ValidatedFileMetadata;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Dịch vụ lưu trữ tệp đính kèm bằng UUID key, cô lập thư mục theo orgId
 * và chống tấn công Path Traversal tuyệt đối (Quy tắc bất biến #8 / KAN-23).
 */
@Service
public class FileStorageService {

    /** Định dạng khóa lưu trữ hợp lệ duy nhất: {@code <orgId>/<uuid>.<ext>}. */
    private static final Pattern SAFE_STORAGE_KEY_PATTERN =
            Pattern.compile("^[a-f0-9-]+/[a-f0-9-]+\\.[a-z0-9]+$");

    private final Path rootStorageDir;
    private final FileValidationService fileValidationService;

    public FileStorageService(
            StorageProperties storageProperties,
            FileValidationService fileValidationService
    ) {
        String configuredDir = (storageProperties != null && storageProperties.localDir() != null
                && !storageProperties.localDir().isBlank())
                ? storageProperties.localDir()
                : "./storage";
        this.rootStorageDir = Paths.get(configuredDir).toAbsolutePath().normalize();
        this.fileValidationService = fileValidationService;
    }

    /**
     * Kiểm tra Magic Bytes / dung lượng <= 10MB rồi lưu tệp MultipartFile xuống đĩa bằng UUID key.
     */
    public StoredFileResult store(UUID orgId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Tệp tải lên không được để trống."
            );
        }
        if (file.getSize() > FileValidationService.MAX_FILE_SIZE_BYTES) {
            throw new ApiException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "FILE_TOO_LARGE",
                    "Kích thước tệp vượt quá giới hạn cho phép 10MB."
            );
        }
        try {
            return store(orgId, file.getOriginalFilename(), file.getBytes());
        } catch (IOException ex) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "INTERNAL_SERVER_ERROR",
                    "Không thể đọc dữ liệu tệp tải lên."
            );
        }
    }

    /**
     * Xác thực và lưu mảng byte xuống thư mục riêng của tổ chức với tên tệp UUID ngẫu nhiên.
     */
    public StoredFileResult store(UUID orgId, String originalFilename, byte[] content) {
        if (orgId == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Thiếu định danh tổ chức khi lưu tệp."
            );
        }

        ValidatedFileMetadata metadata = fileValidationService.validate(originalFilename, content);
        String storageKey = orgId + "/" + UUID.randomUUID() + "." + metadata.extension();
        Path targetPath = resolveSafePath(storageKey);

        try {
            Files.createDirectories(targetPath.getParent());
            Files.write(targetPath, content, StandardOpenOption.CREATE_NEW);
        } catch (IOException ex) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "INTERNAL_SERVER_ERROR",
                    "Không thể lưu tệp vào hệ thống lưu trữ."
            );
        }

        return new StoredFileResult(
                storageKey,
                metadata.originalFilename(),
                metadata.fileType(),
                metadata.mimeType(),
                metadata.sizeBytes(),
                metadata.sha256Hash()
        );
    }

    /**
     * Đọc toàn bộ nội dung byte của tệp theo storageKey (chặn mọi đường dẫn Path Traversal).
     */
    public byte[] readBytes(String storageKey) {
        Path targetPath = resolveSafePath(storageKey);
        if (!Files.exists(targetPath) || !Files.isRegularFile(targetPath)) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "RESOURCE_NOT_FOUND",
                    "Không tìm thấy tệp lưu trữ."
            );
        }
        try {
            return Files.readAllBytes(targetPath);
        } catch (IOException ex) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "INTERNAL_SERVER_ERROR",
                    "Không thể đọc tệp từ hệ thống lưu trữ."
            );
        }
    }

    /**
     * Xóa tệp vật lý nếu tồn tại (dùng khi dọn dẹp lỗi hoặc xóa vĩnh viễn).
     */
    public void deleteIfExists(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        Path targetPath = resolveSafePath(storageKey);
        try {
            Files.deleteIfExists(targetPath);
        } catch (IOException ex) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "INTERNAL_SERVER_ERROR",
                    "Không thể xóa tệp khỏi hệ thống lưu trữ."
            );
        }
    }

    /**
     * Giải mã đường dẫn an toàn 2 lớp:
     * 1. Kiểm tra định dạng khóa nghiêm ngặt (không cho phép "..", "\\", ký tự điều khiển).
     * 2. Xác minh đường dẫn sau khi chuẩn hóa (normalize) vẫn nằm hoàn toàn bên trong rootStorageDir.
     */
    private Path resolveSafePath(String storageKey) {
        if (storageKey == null
                || storageKey.isBlank()
                || storageKey.contains("..")
                || storageKey.contains("\\")
                || storageKey.indexOf('\0') >= 0
                || !SAFE_STORAGE_KEY_PATTERN.matcher(storageKey).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Khóa lưu trữ tệp không hợp lệ."
            );
        }

        Path resolved = rootStorageDir.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootStorageDir)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Đường dẫn lưu trữ vượt ra ngoài phạm vi cho phép."
            );
        }
        return resolved;
    }
}
