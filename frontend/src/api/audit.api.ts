/**
 * Tầng gọi API phân hệ Quét PII cục bộ (KAN-19) & Tra cứu Nhật ký Kiểm toán bất biến (KAN-20).
 */

import { apiRequest } from "./client";
import type {
  AuditLogFilter,
  AuditLogItem,
  PiiScanPreviewRequest,
  PiiScanResult,
} from "../types/audit.types";
import type { PagedResponse } from "../types/common.types";

/**
 * Quét thử PII cục bộ trên văn bản gửi lên (POST /api/v1/security/pii/scan).
 * Hỗ trợ COMPANY_ADMIN, DOC_OWNER và EDITOR mô phỏng 3 chính sách PII.
 */
export function scanPiiPreviewApi(payload: PiiScanPreviewRequest): Promise<PiiScanResult> {
  return apiRequest<PiiScanResult>("/security/pii/scan", {
    method: "POST",
    body: payload,
  });
}

/**
 * Tra cứu Nhật ký Kiểm toán bất biến có lọc và phân trang (GET /api/v1/audit-logs).
 * COMPANY_ADMIN xem toàn công ty; DOC_OWNER chỉ xem phạm vi phòng ban phụ trách.
 */
export function listAuditLogsApi(
  filter: AuditLogFilter = {}
): Promise<PagedResponse<AuditLogItem>> {
  const params = new URLSearchParams();

  if (filter.action) {
    params.set("action", filter.action);
  }
  if (filter.actorId) {
    params.set("actorId", filter.actorId);
  }
  if (filter.targetType) {
    params.set("targetType", filter.targetType);
  }
  if (filter.targetId) {
    params.set("targetId", filter.targetId);
  }
  if (filter.from) {
    params.set("from", filter.from);
  }
  if (filter.to) {
    params.set("to", filter.to);
  }
  params.set("page", String(filter.page ?? 0));
  params.set("size", String(filter.size ?? 20));

  const query = params.toString();
  return apiRequest<PagedResponse<AuditLogItem>>(`/audit-logs?${query}`);
}
