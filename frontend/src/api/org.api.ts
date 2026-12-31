/**
 * Tầng gọi API phân hệ Quản trị Công ty: Phòng ban cố định, Thành viên & Cấu hình Tổ chức (KAN-17 & KAN-56).
 * Quy tắc BR-SEC-01: Tuyệt đối không truyền orgId từ client; Backend tự lấy từ JWT SecurityContext.
 */

import { apiRequest } from "./client";
import type {
  ApproveJoinRequestPayload,
  CreateDepartmentRequest,
  CreateUserRequest,
  CsvImportResponse,
  Department,
  JoinRequestCreatePayload,
  JoinRequestItem,
  JoinRequestStatus,
  OffboardUserResponse,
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

/** Tạo lại mã mời công ty mới (POST /api/v1/orgs/settings/rotate-join-code). */
export function rotateJoinCodeApi(): Promise<OrgSettings> {
  return apiRequest<OrgSettings>("/orgs/settings/rotate-join-code", {
    method: "POST",
  });
}

/** Vô hiệu hóa nhân sự và bàn giao tài liệu hàng loạt (POST /api/v1/users/{id}/offboard). */
export function offboardUserApi(
  userId: string,
  handoverToUserId?: string
): Promise<OffboardUserResponse> {
  return apiRequest<OffboardUserResponse>(`/users/${userId}/offboard`, {
    method: "POST",
    body: handoverToUserId ? { handoverToUserId } : {},
  });
}

/** Import danh sách nhân sự từ tệp CSV (POST /api/v1/users/import-csv). */
export function importUsersCsvApi(
  file: File,
  defaultPassword?: string
): Promise<CsvImportResponse> {
  const formData = new FormData();
  formData.append("file", file);
  const query =
    defaultPassword && defaultPassword.trim()
      ? `?defaultPassword=${encodeURIComponent(defaultPassword.trim())}`
      : "";
  return apiRequest<CsvImportResponse>(`/users/import-csv${query}`, {
    method: "POST",
    body: formData,
  });
}

/** Nhân viên mới gửi yêu cầu gia nhập bằng mã mời (POST /api/v1/auth/join-request). */
export function submitJoinRequestApi(
  payload: JoinRequestCreatePayload
): Promise<JoinRequestItem> {
  return apiRequest<JoinRequestItem>("/auth/join-request", {
    method: "POST",
    body: payload,
    requiresAuth: false,
  });
}

/** Lấy danh sách yêu cầu gia nhập công ty — COMPANY_ADMIN (GET /api/v1/join-requests). */
export function listJoinRequestsApi(
  status?: JoinRequestStatus
): Promise<JoinRequestItem[]> {
  const query = status ? `?status=${status}` : "";
  return apiRequest<JoinRequestItem[]>(`/join-requests${query}`);
}

/** Duyệt yêu cầu gia nhập — COMPANY_ADMIN (POST /api/v1/join-requests/{id}/approve). */
export function approveJoinRequestApi(
  joinRequestId: string,
  payload: ApproveJoinRequestPayload
): Promise<UserMember> {
  return apiRequest<UserMember>(`/join-requests/${joinRequestId}/approve`, {
    method: "POST",
    body: payload,
  });
}

/** Từ chối yêu cầu gia nhập — COMPANY_ADMIN (POST /api/v1/join-requests/{id}/reject). */
export function rejectJoinRequestApi(
  joinRequestId: string,
  rejectReason?: string
): Promise<JoinRequestItem> {
  return apiRequest<JoinRequestItem>(`/join-requests/${joinRequestId}/reject`, {
    method: "POST",
    body: rejectReason && rejectReason.trim() ? { rejectReason: rejectReason.trim() } : {},
  });
}

/** Xóa bản ghi lịch sử yêu cầu gia nhập đã xử lý (DELETE /api/v1/join-requests/{id}). */
export function deleteJoinRequestApi(joinRequestId: string): Promise<void> {
  return apiRequest<void>(`/join-requests/${joinRequestId}`, {
    method: "DELETE",
  });
}
