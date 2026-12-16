/**
 * Định nghĩa các kiểu dữ liệu cho phân hệ Quét PII cục bộ & Nhật ký Kiểm toán bất biến (KAN-19, KAN-20, KAN-56).
 */

import type { PiiPolicy } from "./auth.types";

/** Danh mục loại PII được PiiScannerService nhận diện (NĐ 13/2023/NĐ-CP). */
export type PiiType =
  | "CCCD"
  | "CMND"
  | "PHONE_VN"
  | "PERSONAL_EMAIL"
  | "BANK_ACCOUNT"
  | "TAX_ID_VN"
  | "PERSONAL_SALARY";

/** Hành động bảo vệ đã áp dụng sau khi quét PII. */
export type PiiActionTaken = "NONE" | "BLOCKED" | "MASKED" | "RESTRICTED_NO_AI";

/** Cờ cảnh báo PII an toàn (tuyệt đối không chứa giá trị nhạy cảm gốc). */
export interface PiiFlag {
  type: PiiType;
  count: number;
  lineNumbers: number[];
  description: string;
}

/** Dữ liệu gửi lên POST /api/v1/security/pii/scan để mô phỏng quét thử PII cục bộ. */
export interface PiiScanPreviewRequest {
  content: string;
  overridePolicy?: PiiPolicy;
  enforce?: boolean;
}

/** Kết quả tổng hợp sau khi chạy bộ quét PII cục bộ. */
export interface PiiScanResult {
  piiDetected: boolean;
  payrollDetected: boolean;
  appliedPolicy: PiiPolicy;
  actionTaken: PiiActionTaken;
  aiAllowed: boolean;
  forceRestricted: boolean;
  flags: PiiFlag[];
  sanitizedTextForAi: string | null;
}

/** Một dòng Nhật ký Kiểm toán bất biến từ GET /api/v1/audit-logs. */
export interface AuditLogItem {
  id: string;
  orgId: string;
  actorId: string | null;
  actorEmail: string | null;
  actorFullName: string | null;
  action: string;
  targetType: string | null;
  targetId: string | null;
  metadata: Record<string, unknown>;
  createdAt: string;
}

/** Bộ lọc tìm kiếm Nhật ký Kiểm toán gửi lên query string của GET /api/v1/audit-logs. */
export interface AuditLogFilter {
  action?: string;
  actorId?: string;
  targetType?: string;
  targetId?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}
