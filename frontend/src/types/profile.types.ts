/**
 * Kiểu dữ liệu cho màn hình Hồ sơ Cá nhân (/profile) dành cho cả 5 vai trò (KAN-162).
 */

import type { Role, UserStatus } from "./auth.types";

/** Thông tin tóm tắt phòng ban trực thuộc. */
export interface ProfileDepartmentSummary {
  id: string;
  name: string;
}

/** Dữ liệu hồ sơ cá nhân đầy đủ trả về từ GET/PUT /api/v1/profile. */
export interface ProfileDetails {
  id: string;
  orgId: string | null;
  orgName: string | null;
  orgSlug: string | null;
  email: string;
  fullName: string;
  avatarUrl: string | null;
  role: Role;
  status: UserStatus;
  tokenVersion: number;
  departments: ProfileDepartmentSummary[];
  createdAt: string;
}

/** Payload gửi lên PUT /api/v1/profile. */
export interface UpdateProfileRequest {
  fullName: string;
  avatarUrl?: string | null;
}

/** Kết quả trả về từ POST /api/v1/profile/revoke-sessions. */
export interface RevokeSessionsResponse {
  message: string;
  tokenVersion: number;
}
