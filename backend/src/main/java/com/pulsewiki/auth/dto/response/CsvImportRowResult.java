package com.pulsewiki.auth.dto.response;

/**
 * Kết quả xử lý từng dòng khi Import CSV nhân sự (KAN-167).
 */
public record CsvImportRowResult(
        int rowNumber,
        String email,
        boolean success,
        String message
) {
}
