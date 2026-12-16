/**
 * Tầng gọi API phân hệ Quản trị Công ty: Phòng ban cố định, Thành viên & Cấu hình Tổ chức (KAN-17 & KAN-56).
 * Quy tắc BR-SEC-01: Tuyệt đối không truyền orgId từ client; Backend tự lấy từ JWT SecurityContext.
 */

import { apiRequest } from "./client";
import type {
  CreateDepartmentRequest,
  CreateUserRequest,
  Department,
  OrgSettings,
  UpdateDepartmentRequest,
  UpdateOrgSettingsRequest,
  UpdateUserRequest,
  UserMember,
} from "../types/org.types";

/** Lấy danh sách phòng ban cố định của công ty hiện tại (GET /api/v1/departments). */
export function listDepartmentsApi(): Promise<Department[]> {
  return apiRequest<Department[]>("/departments");
}

/** Tạo phòng ban cố định mới — chỉ COMPANY_ADMIN (POST /api/v1/departments). */
export function createDepartmentApi(payload: CreateDepartmentRequest): Promise<Department> {
  return apiRequest<Department>("/departments", {
    method: "POST",
    body: payload,
  });
}

/** Cập nhật tên / mô tả phòng ban — chỉ COMPANY_ADMIN (PUT /api/v1/departments/{id}). */
export function updateDepartmentApi(
  departmentId: string,
  payload: UpdateDepartmentRequest
): Promise<Department> {
  return apiRequest<Department>(`/departments/${departmentId}`, {
    method: "PUT",
    body: payload,
  });
}

/** Xóa mềm phòng ban (bị chặn 409 nếu còn tài liệu đang hoạt động) — chỉ COMPANY_ADMIN. */
export function deleteDepartmentApi(departmentId: string): Promise<void> {
  return apiRequest<void>(`/departments/${departmentId}`, {
    method: "DELETE",
  });
}

/** Lấy danh sách thành viên trong tổ chức — chỉ COMPANY_ADMIN (GET /api/v1/users). */
export function listUsersApi(): Promise<UserMember[]> {
  return apiRequest<UserMember[]>("/users");
}

/** Thêm thành viên mới vào tổ chức — chỉ COMPANY_ADMIN (POST /api/v1/users). */
export function createUserApi(payload: CreateUserRequest): Promise<UserMember> {
  return apiRequest<UserMember>("/users", {
    method: "POST",
    body: payload,
  });
}

/**
 * Cập nhật vai trò, phòng ban hoặc vô hiệu hóa thành viên (PATCH /api/v1/users/{id}).
 * Mọi thay đổi quyền đều tự động tăng token_version để thu hồi JWT cũ ngay lập tức.
 */
export function updateUserApi(
  userId: string,
  payload: UpdateUserRequest
): Promise<UserMember> {
  return apiRequest<UserMember>(`/users/${userId}`, {
    method: "PATCH",
    body: payload,
  });
}

/** Đọc cấu hình công ty (tên tổ chức, joinCode, piiPolicy, reviewCycleDays, ragMinRerankScore). */
export function getOrgSettingsApi(): Promise<OrgSettings> {
  return apiRequest<OrgSettings>("/orgs/settings");
}

/** Cập nhật cấu hình công ty — chỉ COMPANY_ADMIN (PUT /api/v1/orgs/settings). */
export function updateOrgSettingsApi(
  payload: UpdateOrgSettingsRequest
): Promise<OrgSettings> {
  return apiRequest<OrgSettings>("/orgs/settings", {
    method: "PUT",
    body: payload,
  });
}
