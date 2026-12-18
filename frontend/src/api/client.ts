/**
 * HTTP Client tập trung của Frontend PulseWiki AI.
 *
 * Chức năng chính:
 * 1. Tự động gắn header Authorization: Bearer <accessToken> cho các yêu cầu cần xác thực.
 * 2. Hỗ trợ tùy chọn "Ghi nhớ đăng nhập" (lưu phiên bền vững ở localStorage hoặc theo tab ở sessionStorage).
 * 3. Tự động làm mới token an toàn (single-flight mutex) khi phiên truy cập hết hạn.
 * 4. Xóa sạch trạng thái đăng nhập ngay lập tức khi phiên bị thu hồi (đổi mật khẩu / thay đổi quyền).
 */

import type { AuthTokenResponse } from "../types/auth.types";
import type { ApiErrorPayload, HealthStatus, ValidationFieldError } from "../types/common.types";

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? "/api/v1";

/** Khóa lưu trữ token và tùy chọn ghi nhớ email an toàn (tuyệt đối không lưu mật khẩu thô). */
const ACCESS_TOKEN_KEY = "pulsewiki_access_token";
const REFRESH_TOKEN_KEY = "pulsewiki_refresh_token";
const REMEMBER_EMAIL_KEY = "pulsewiki_remembered_email";

/** Callback đăng ký từ AuthProvider để tự động đăng xuất khi token bị thu hồi. */
type SessionRevokedListener = (reasonMessage?: string) => void;
let sessionRevokedListener: SessionRevokedListener | null = null;

/** Promise dùng chung cho single-flight refresh token nhằm tránh nhiều request cùng refresh song song. */
let activeRefreshPromise: Promise<string | null> | null = null;

/**
 * Lớp lỗi chuẩn hóa cho mọi phản hồi không thành công từ máy chủ.
 */
export class ApiError extends Error {
  public readonly status: number;
  public readonly error: string;
  public readonly details?: ValidationFieldError[] | Record<string, unknown> | null;

  constructor(payload: ApiErrorPayload) {
    super(payload.message || "Yêu cầu không thành công.");
    this.name = "ApiError";
    this.status = payload.status;
    this.error = payload.error;
    this.details = payload.details;
  }

  /** Trả về danh sách lỗi theo từng trường nếu đây là lỗi kiểm tra đầu vào. */
  public getFieldErrors(): ValidationFieldError[] {
    if (Array.isArray(this.details)) {
      return this.details.filter(
        (item): item is ValidationFieldError =>
          typeof item === "object" &&
          item !== null &&
          typeof item.field === "string" &&
          typeof item.message === "string"
      );
    }
    return [];
  }

  /** Trả về object ngữ cảnh details nếu tồn tại. */
  public getDetailObject(): Record<string, unknown> | null {
    if (this.details && !Array.isArray(this.details) && typeof this.details === "object") {
      return this.details;
    }
    return null;
  }
}

/** Đăng ký hàm xử lý khi phiên bị thu hồi hoặc hết hạn. */
export function registerSessionRevokedListener(listener: SessionRevokedListener | null): void {
  sessionRevokedListener = listener;
}

/**
 * Lưu cặp Access Token & Refresh Token vào localStorage (nếu ghi nhớ đăng nhập)
 * hoặc sessionStorage (nếu chỉ đăng nhập trong phiên trình duyệt hiện tại).
 */
export function saveAuthTokens(
  accessToken: string,
  refreshToken: string,
  remember = true
): void {
  clearAuthTokens();
  const targetStorage = remember ? localStorage : sessionStorage;
  targetStorage.setItem(ACCESS_TOKEN_KEY, accessToken);
  targetStorage.setItem(REFRESH_TOKEN_KEY, refreshToken);
}

/** Kiểm tra phiên hiện tại có đang ở chế độ lưu bền vững (localStorage) hay không. */
function isPersistentSession(): boolean {
  return Boolean(localStorage.getItem(REFRESH_TOKEN_KEY));
}

/** Đọc Access Token hiện tại (ưu tiên localStorage, fallback sessionStorage). */
export function getAccessToken(): string | null {
  return localStorage.getItem(ACCESS_TOKEN_KEY) ?? sessionStorage.getItem(ACCESS_TOKEN_KEY);
}

/** Đọc Refresh Token hiện tại. */
export function getRefreshToken(): string | null {
  return localStorage.getItem(REFRESH_TOKEN_KEY) ?? sessionStorage.getItem(REFRESH_TOKEN_KEY);
}

/** Xóa toàn bộ token khỏi cả localStorage và sessionStorage. */
export function clearAuthTokens(): void {
  localStorage.removeItem(ACCESS_TOKEN_KEY);
  localStorage.removeItem(REFRESH_TOKEN_KEY);
  sessionStorage.removeItem(ACCESS_TOKEN_KEY);
  sessionStorage.removeItem(REFRESH_TOKEN_KEY);
}

/** Lưu hoặc xóa email đã ghi nhớ cho lần đăng nhập tiếp theo. */
export function saveRememberedEmail(email: string | null): void {
  if (email && email.trim()) {
    localStorage.setItem(REMEMBER_EMAIL_KEY, email.trim());
  } else {
    localStorage.removeItem(REMEMBER_EMAIL_KEY);
  }
}

/** Đọc email đã ghi nhớ từ lần đăng nhập trước (nếu có). */
export function getRememberedEmail(): string {
  return localStorage.getItem(REMEMBER_EMAIL_KEY) ?? "";
}

/**
 * Thử làm mới phiên đăng nhập với cơ chế single-flight mutex.
 * Trả về accessToken mới nếu thành công, hoặc null nếu thất bại.
 */
async function performTokenRefresh(): Promise<string | null> {
  if (activeRefreshPromise) {
    return activeRefreshPromise;
  }

  const refreshToken = getRefreshToken();
  if (!refreshToken) {
    return null;
  }

  const keepPersistent = isPersistentSession();

  activeRefreshPromise = (async () => {
    try {
      const response = await fetch(`${API_BASE}/auth/refresh`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json; charset=UTF-8",
          Accept: "application/json",
        },
        body: JSON.stringify({ refreshToken }),
      });

      if (!response.ok) {
        return null;
      }

      const data = (await response.json()) as AuthTokenResponse;
      saveAuthTokens(data.accessToken, data.refreshToken, keepPersistent);
      return data.accessToken;
    } catch {
      return null;
    } finally {
      activeRefreshPromise = null;
    }
  })();

  return activeRefreshPromise;
}

/** Phân tích thân lỗi JSON chuẩn từ máy chủ. */
async function parseErrorResponse(response: Response): Promise<ApiError> {
  try {
    const body = (await response.json()) as Partial<ApiErrorPayload>;
    return new ApiError({
      timestamp: body.timestamp ?? new Date().toISOString(),
      status: body.status ?? response.status,
      error: body.error ?? "REQUEST_FAILED",
      message: body.message ?? "Yêu cầu chưa thể xử lý. Vui lòng thử lại sau.",
      details: body.details ?? null,
    });
  } catch {
    return new ApiError({
      timestamp: new Date().toISOString(),
      status: response.status,
      error: "REQUEST_FAILED",
      message: "Không thể đọc phản hồi từ máy chủ. Vui lòng thử lại sau.",
    });
  }
}

/** Tùy chọn cho hàm apiRequest. */
export interface ApiRequestOptions {
  method?: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
  body?: unknown;
  /** Mặc định true: tự gắn Bearer token và hỗ trợ auto-refresh. */
  requiresAuth?: boolean;
  /** Cờ nội bộ tránh vòng lặp vô hạn khi thử lại sau refresh. */
  _isRetryAfterRefresh?: boolean;
}

/**
 * Hàm gọi REST API thống nhất cho toàn bộ ứng dụng Frontend.
 */
export async function apiRequest<T>(path: string, options: ApiRequestOptions = {}): Promise<T> {
  const {
    method = "GET",
    body,
    requiresAuth = true,
    _isRetryAfterRefresh = false,
  } = options;

  const isFormData = typeof FormData !== "undefined" && body instanceof FormData;
  const headers: Record<string, string> = {
    Accept: "application/json",
  };

  if (body !== undefined && !isFormData) {
    headers["Content-Type"] = "application/json; charset=UTF-8";
  }

  if (requiresAuth) {
    const token = getAccessToken();
    if (token) {
      headers.Authorization = `Bearer ${token}`;
    }
  }

  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : isFormData ? body : JSON.stringify(body),
    });
  } catch {
    throw new ApiError({
      timestamp: new Date().toISOString(),
      status: 0,
      error: "NETWORK_ERROR",
      message:
        "Không thể kết nối tới máy chủ. Vui lòng kiểm tra kết nối mạng hoặc thử lại sau ít phút.",
    });
  }

  if (response.ok) {
    if (response.status === 204) {
      return undefined as T;
    }
    const text = await response.text();
    if (!text) {
      return undefined as T;
    }
    return JSON.parse(text) as T;
  }

  const apiError = await parseErrorResponse(response);

  // Tự động làm mới phiên khi access token hết hạn
  if (
    requiresAuth &&
    !_isRetryAfterRefresh &&
    response.status === 401 &&
    apiError.error === "AUTH_TOKEN_EXPIRED"
  ) {
    const newAccessToken = await performTokenRefresh();
    if (newAccessToken) {
      return apiRequest<T>(path, {
        method,
        body,
        requiresAuth,
        _isRetryAfterRefresh: true,
      });
    }
    clearAuthTokens();
    sessionRevokedListener?.("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
    throw apiError;
  }

  // Xóa sạch phiên đăng nhập ngay khi nhận thông báo thu hồi quyền truy cập
  if (requiresAuth && response.status === 401 && apiError.error === "AUTH_TOKEN_REVOKED") {
    clearAuthTokens();
    sessionRevokedListener?.(
      "Phiên đăng nhập của bạn đã hết hiệu lực (do đổi mật khẩu hoặc thay đổi quyền truy cập). Vui lòng đăng nhập lại."
    );
  }

  throw apiError;
}

/** Kiểm tra nhanh trạng thái hoạt động của máy chủ hệ thống. */
export function fetchHealth(): Promise<HealthStatus> {
  return apiRequest<HealthStatus>("/health", { requiresAuth: false });
}

/**
 * Tải xuống tệp nhị phân có gắn xác thực Bearer token và tự động làm mới token khi hết hạn.
 */
export async function apiDownloadBlob(
  path: string,
  fallbackFilename: string,
  _isRetryAfterRefresh = false
): Promise<void> {
  const headers: Record<string, string> = {};
  const token = getAccessToken();
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }

  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, { method: "GET", headers });
  } catch {
    throw new ApiError({
      timestamp: new Date().toISOString(),
      status: 0,
      error: "NETWORK_ERROR",
      message: "Không thể kết nối tới máy chủ để tải tệp.",
    });
  }

  if (!response.ok) {
    const apiError = await parseErrorResponse(response);
    if (!_isRetryAfterRefresh && response.status === 401 && apiError.error === "AUTH_TOKEN_EXPIRED") {
      const newAccessToken = await performTokenRefresh();
      if (newAccessToken) {
        return apiDownloadBlob(path, fallbackFilename, true);
      }
      clearAuthTokens();
      sessionRevokedListener?.("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
    }
    throw apiError;
  }

  const blob = await response.blob();
  const disposition = response.headers.get("Content-Disposition") ?? "";
  const match = /filename\*?=(?:UTF-8'')?["']?([^"';\n]+)["']?/i.exec(disposition);
  const filename = match?.[1] ? decodeURIComponent(match[1]) : fallbackFilename;

  const objectUrl = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = objectUrl;
  anchor.download = filename;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(objectUrl);
}
