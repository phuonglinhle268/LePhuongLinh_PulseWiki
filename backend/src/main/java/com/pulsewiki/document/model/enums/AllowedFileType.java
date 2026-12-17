package com.pulsewiki.document.model.enums;

/**
 * Danh mục định dạng tệp được phép tải lên hệ thống PulseWiki AI (SRS §4.3 / KAN-23).
 * Mỗi định dạng gắn kèm phần mở rộng chuẩn, MIME type chính thức và cờ xác định ảnh scan.
 */
public enum AllowedFileType {

    PDF("pdf", "application/pdf", false),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", false),
    PNG("png", "image/png", true),
    JPG("jpg", "image/jpeg", true),
    TXT("txt", "text/plain", false),
    MD("md", "text/markdown", false);

    private final String extension;
    private final String mimeType;
    private final boolean image;

    AllowedFileType(String extension, String mimeType, boolean image) {
        this.extension = extension;
        this.mimeType = mimeType;
        this.image = image;
    }

    /** Phần mở rộng chuẩn viết thường (không gồm dấu chấm). */
    public String getExtension() {
        return extension;
    }

    /** MIME type chuẩn trả về cho header Content-Type khi tải xuống. */
    public String getMimeType() {
        return mimeType;
    }

    /** Trả về true nếu tệp là ảnh scan (PNG/JPG) cần qua bước xử lý OCR. */
    public boolean isImage() {
        return image;
    }
}
