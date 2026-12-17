package com.pulsewiki.document.service;

import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.response.ValidatedFileMetadata;
import com.pulsewiki.document.model.enums.AllowedFileType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Dịch vụ kiểm tra an toàn tệp tải lên theo Quy tắc bất biến #8 & SRS §4.3 (KAN-23):
 * 1. Giới hạn dung lượng tối đa 10 MB (vượt quá trả 413 FILE_TOO_LARGE).
 * 2. Kiểm tra Magic Bytes thật sự bên trong tệp, không tin tưởng Content-Type hay đuôi file từ client.
 * 3. Tính mã băm SHA-256 phục vụ phát hiện trùng lặp tuyệt đối ở bước Smart Upload IDP.
 */
@Service
public class FileValidationService {

    /** Giới hạn kích thước tối đa mỗi tệp: 10 MB. */
    public static final long MAX_FILE_SIZE_BYTES = 10L * 1024L * 1024L;

    private static final byte[] PDF_MAGIC = new byte[]{0x25, 0x50, 0x44, 0x46, 0x2D}; // %PDF-
    private static final byte[] PNG_MAGIC = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };
    private static final byte[] ZIP_MAGIC = new byte[]{0x50, 0x4B, 0x03, 0x04}; // PK\x03\x04

    /**
     * Xác thực dung lượng, Magic Bytes và tính SHA-256 cho mảng byte tệp tải lên.
     */
    public ValidatedFileMetadata validate(String rawFilename, byte[] content) {
        if (content == null || content.length == 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Tệp tải lên không được để trống."
            );
        }

        if (content.length > MAX_FILE_SIZE_BYTES) {
            throw new ApiException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "FILE_TOO_LARGE",
                    "Kích thước tệp vượt quá giới hạn cho phép 10MB."
            );
        }

        String safeFilename = sanitizeDisplayFilename(rawFilename);
        String declaredExt = extractLowerExtension(safeFilename);
        AllowedFileType detectedType = detectAndVerifyType(declaredExt, content);
        String sha256 = computeSha256Hex(content);

        return new ValidatedFileMetadata(
                safeFilename,
                detectedType,
                detectedType.getExtension(),
                detectedType.getMimeType(),
                content.length,
                sha256
        );
    }

    /**
     * Làm sạch tên tệp gốc: chỉ giữ lại tên file cuối cùng, loại bỏ hoàn toàn dấu / \ .. để chống Path Traversal.
     */
    public String sanitizeDisplayFilename(String rawFilename) {
        if (rawFilename == null || rawFilename.isBlank()) {
            return "untitled";
        }
        String normalized = rawFilename.replace('\\', '/');
        int lastSlash = normalized.lastIndexOf('/');
        String baseName = lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized;
        baseName = baseName.replace("..", "").replaceAll("[\\p{Cntrl}]", "").trim();
        return baseName.isEmpty() ? "untitled" : baseName;
    }

    /**
     * Nhận diện định dạng thật dựa trên Magic Bytes (và kiểm tra cấu trúc OOXML cho DOCX).
     */
    private AllowedFileType detectAndVerifyType(String declaredExt, byte[] bytes) {
        if (startsWith(bytes, PDF_MAGIC)) {
            return AllowedFileType.PDF;
        }
        if (startsWith(bytes, PNG_MAGIC)) {
            return AllowedFileType.PNG;
        }
        if (isJpegMagic(bytes)) {
            return AllowedFileType.JPG;
        }
        if (startsWith(bytes, ZIP_MAGIC)) {
            // Chỉ chấp nhận ZIP nếu thực sự là cấu trúc tài liệu Word OOXML (.docx)
            if ("docx".equals(declaredExt) && isGenuineDocxZip(bytes)) {
                return AllowedFileType.DOCX;
            }
            throw unsupportedTypeException();
        }

        // Các tệp văn bản thuần (.txt / .md) không có Magic Bytes cố định:
        // bắt buộc phải giải mã UTF-8 hợp lệ, không chứa null-byte và không mang chữ ký nhị phân nguy hiểm.
        if (("txt".equals(declaredExt) || "md".equals(declaredExt)) && isSafeUtf8Text(bytes)) {
            return "md".equals(declaredExt) ? AllowedFileType.MD : AllowedFileType.TXT;
        }

        throw unsupportedTypeException();
    }

    private ApiException unsupportedTypeException() {
        return new ApiException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "UNSUPPORTED_FILE_TYPE",
                "Định dạng tệp không hợp lệ hoặc nội dung tệp không khớp chữ ký cho phép (chỉ hỗ trợ PDF, DOCX, TXT, MD, PNG, JPG)."
        );
    }

    private boolean startsWith(byte[] content, byte[] prefix) {
        if (content.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (content[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private boolean isJpegMagic(byte[] bytes) {
        return bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF;
    }

    /**
     * Kiểm tra bên trong file ZIP có đúng cấu trúc chuẩn của Microsoft Word (.docx) hay không,
     * tránh kẻ xấu đổi đuôi file .zip / .jar / .exe thành .docx.
     */
    private boolean isGenuineDocxZip(byte[] bytes) {
        boolean hasContentTypes = false;
        boolean hasWordDocument = false;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            int inspected = 0;
            while ((entry = zis.getNextEntry()) != null && inspected < 100) {
                inspected++;
                String name = entry.getName();
                if ("[Content_Types].xml".equals(name)) {
                    hasContentTypes = true;
                } else if ("word/document.xml".equals(name)) {
                    hasWordDocument = true;
                }
                if (hasContentTypes && hasWordDocument) {
                    return true;
                }
            }
        } catch (IOException ex) {
            return false;
        }
        return false;
    }

    private boolean isSafeUtf8Text(byte[] bytes) {
        // Loại bỏ tệp chứa byte 0x00 (dấu hiệu file nhị phân / thực thi)
        for (byte b : bytes) {
            if (b == 0x00) {
                return false;
            }
        }
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException ex) {
            return false;
        }
    }

    private String extractLowerExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String computeSha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(bytes);
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Không khởi tạo được thuật toán SHA-256", ex);
        }
    }
}
