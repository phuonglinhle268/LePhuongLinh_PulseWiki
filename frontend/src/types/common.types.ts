/**
 * Định nghĩa các kiểu dữ liệu dùng chung trên toàn hệ thống Frontend PulseWiki AI.
 * Khớp 100% với hợp đồng API tại docs/API_CONTRACT.md.
 */

/** Trạng thái sức khỏe hệ thống từ GET /api/v1/health. */
export interface HealthStatus {
  service: string;
  status: string;
  database: string;
  pgvector: boolean;
  timestamp: string;
}

/** Cấu trúc 1 lỗi kiểm tra đầu vào cho từng trường (khi error = VALIDATION_ERROR). */
export interface ValidationFieldError {
  field: string;
  message: string;
}

/**
 * Định dạng JSON lỗi thống nhất từ GlobalExceptionHandler của Backend.
 * Mọi mã lỗi 4xx/5xx đều đi qua chuẩn này.
 */
export interface ApiErrorPayload {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  details?: ValidationFieldError[] | Record<string, unknown> | null;
}

/** Cấu trúc danh sách phân trang chuẩn (PagedResponse<T> ở Backend). */
export interface PagedResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
