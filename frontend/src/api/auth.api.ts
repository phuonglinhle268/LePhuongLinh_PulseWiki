/**
 * Tầng gọi API phân hệ Xác thực & Khởi tạo Không gian làm việc (KAN-15, KAN-16, KAN-50).
 */

import { apiRequest } from "./client";
import type {
  AuthTokenResponse,
  ChangePasswordRequest,
  ChangePasswordResponse,
  LoginRequest,
  RegisterWorkspaceRequest,
  RegisterWorkspaceResponse,
  UserProfile,
} from "../types/auth.types";

/** Đăng nhập bằng email & mật khẩu (POST /api/v1/auth/login). */
export function loginApi(payload: LoginRequest): Promise<AuthTokenResponse> {
  return apiRequest<AuthTokenResponse>("/auth/login", {
    method: "POST",
    body: payload,
    requiresAuth: false,
  });
}

/** Đăng ký không gian làm việc mới + tự động cấp gói FREE (POST /api/v1/auth/register-workspace). */
export function registerWorkspaceApi(
  payload: RegisterWorkspaceRequest
): Promise<RegisterWorkspaceResponse> {
  return apiRequest<RegisterWorkspaceResponse>("/auth/register-workspace", {
    method: "POST",
    body: payload,
    requiresAuth: false,
  });
}

/** Lấy thông tin hồ sơ người dùng hiện tại từ JWT hợp lệ (GET /api/v1/auth/me). */
export function fetchMeApi(): Promise<UserProfile> {
  return apiRequest<UserProfile>("/auth/me", {
    method: "GET",
    requiresAuth: true,
  });
}

/** Đổi mật khẩu và tăng token_version để vô hiệu hóa toàn bộ JWT cũ (POST /api/v1/auth/change-password). */
export function changePasswordApi(
  payload: ChangePasswordRequest
): Promise<ChangePasswordResponse> {
  return apiRequest<ChangePasswordResponse>("/auth/change-password", {
    method: "POST",
    body: payload,
    requiresAuth: true,
  });
}
