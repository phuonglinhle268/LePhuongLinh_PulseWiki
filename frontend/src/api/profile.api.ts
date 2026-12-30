/**
 * Tầng gọi API cho Hồ sơ Cá nhân & Thu hồi phiên đăng nhập (KAN-162).
 */

import { apiRequest } from "./client";
import type {
  ProfileDetails,
  RevokeSessionsResponse,
  UpdateProfileRequest,
} from "../types/profile.types";

/** Lấy thông tin hồ sơ cá nhân mới nhất từ máy chủ (GET /api/v1/profile). */
export function getProfileApi(): Promise<ProfileDetails> {
  return apiRequest<ProfileDetails>("/profile", {
    method: "GET",
    requiresAuth: true,
  });
}

/** Cập nhật họ tên hiển thị và ảnh đại diện của người dùng hiện tại (PUT /api/v1/profile). */
export function updateProfileApi(
  payload: UpdateProfileRequest
): Promise<ProfileDetails> {
  return apiRequest<ProfileDetails>("/profile", {
    method: "PUT",
    body: payload,
    requiresAuth: true,
  });
}

/** Tải lên ảnh đại diện từ máy (POST /api/v1/profile/avatar). */
export function uploadAvatarApi(file: File): Promise<ProfileDetails> {
  const formData = new FormData();
  formData.append("file", file);
  return apiRequest<ProfileDetails>("/profile/avatar", {
    method: "POST",
    body: formData,
    requiresAuth: true,
  });
}

/** Thu hồi toàn bộ phiên đăng nhập trên mọi thiết bị bằng cách tăng token_version (POST /api/v1/profile/revoke-sessions). */
export function revokeAllSessionsApi(): Promise<RevokeSessionsResponse> {
  return apiRequest<RevokeSessionsResponse>("/profile/revoke-sessions", {
    method: "POST",
    requiresAuth: true,
  });
}
