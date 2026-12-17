package com.pulsewiki.document.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cấu hình nơi lưu trữ tệp đính kèm của PulseWiki AI (KAN-23).
 *
 * @param mode chế độ lưu trữ (mặc định "local" trong P0)
 * @param localDir đường dẫn thư mục lưu trữ cục bộ (mặc định "./storage")
 */
@ConfigurationProperties(prefix = "pulsewiki.storage")
public record StorageProperties(
        String mode,
        String localDir
) {
}
