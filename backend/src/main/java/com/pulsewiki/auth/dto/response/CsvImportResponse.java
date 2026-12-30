package com.pulsewiki.auth.dto.response;

import java.util.List;

/**
 * Báo cáo tổng hợp kết quả Import CSV nhân sự (POST /api/v1/users/import-csv, KAN-167).
 */
public record CsvImportResponse(
        int totalRows,
        int successCount,
        int failedCount,
        List<CsvImportRowResult> results
) {
}
