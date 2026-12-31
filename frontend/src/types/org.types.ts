/**
 * Định nghĩa các kiểu dữ liệu cho phân hệ Quản trị Tổ chức (Phòng ban, Thành viên, Cấu hình) — KAN-17 & KAN-56.
 */

import type { PiiPolicy, Role, UserStatus } from "./auth.types";

/** Phòng ban cố định (Space) thuộc tổ chức. */
export interface Department {
  id: string;
  orgId: string;
  name: string;
  description: string | null;
  createdAt: string;
}

/** Dữ liệu tạo phòng ban mới (POST /api/v1/departments). */
export interface CreateDepartmentRequest {
  name: string;
  description?: string;
}

/** Dữ liệu cập nhật phòng ban (PUT /api/v1/departments/{id}). */
export interface UpdateDepartmentRequest {
  name: string;
  description?: string;
}

/** Thành viên trong danh sách quản trị nhân sự (GET /api/v1/users). */
export interface UserMember {
  id: string;
  orgId: string;
  email: string;
  fullName: string;
  role: Role;
  status: UserStatus;
  departmentIds: string[];
  createdAt: string;
  ownedDocumentCount?: number;
}

/** Kết quả vô hiệu hóa nhân sự kèm số lượng tài liệu bàn giao (POST /api/v1/users/{id}/offboard). */
export interface OffboardUserResponse {
  user: UserMember;
  reassignedDocumentCount: number;
  message: string;
}

/** Kết quả từng dòng khi Import CSV nhân sự. */
export interface CsvImportRowResult {
  rowNumber: number;
  email: string;
  success: boolean;
  message: string;
}

/** Báo cáo tổng hợp Import CSV nhân sự (POST /api/v1/users/import-csv). */
export interface CsvImportResponse {
  totalRows: number;
  successCount: number;
  failedCount: number;
  results: CsvImportRowResult[];
}

export type JoinRequestStatus = "PENDING" | "APPROVED" | "REJECTED";

/** Yêu cầu xin gia nhập công ty bằng mã mời (GET /api/v1/join-requests). */
export interface JoinRequestItem {
  id: string;
  orgId: string;
  orgName: string | null;
  email: string;
  fullName: string;
  note: string | null;
  rejectReason: string | null;
  status: JoinRequestStatus;
  reviewedBy: string | null;
  reviewedAt: string | null;
  createdAt: string;
}

/** Payload gửi yêu cầu gia nhập công khai (POST /api/v1/auth/join-request). */
export interface JoinRequestCreatePayload {
  inviteCode: string;
  fullName: string;
  email: string;
  password: string;
  note?: string;
}

/** Payload duyệt yêu cầu gia nhập (POST /api/v1/join-requests/{id}/approve). */
export interface ApproveJoinRequestPayload {
  role: Role;
  departmentIds: string[];
}

/** Dữ liệu tạo thành viên mới trong công ty (POST /api/v1/users). */
export interface CreateUserRequest {
  fullName: string;
  email: string;
  password: string;
  role: Role;
  departmentIds: string[];
}

/**
 * Dữ liệu cập nhật thành viên (PATCH /api/v1/users/{id}).
 * Khi vô hiệu hóa Doc Owner đang sở hữu tài liệu, bắt buộc truyền reassignOwnerId.
 */
export interface UpdateUserRequest {
  role?: Role;
  departmentIds?: string[];
  status?: UserStatus;
  reassignOwnerId?: string;
}

/** Cấu hình quản trị tri thức & bảo mật của công ty (GET /api/v1/orgs/settings). */
export interface OrgSettings {
  orgId: string;
  orgName: string;
  slug: string;
  joinCode: string;
  allowedEmailDomain: string | null;
  reviewCycleDays: number;
  piiPolicy: PiiPolicy;
  ragMinRerankScore: number;
}

/** Dữ liệu cập nhật cấu hình công ty (PUT /api/v1/orgs/settings). */
export interface UpdateOrgSettingsRequest {
  reviewCycleDays: number;
  piiPolicy: PiiPolicy;
  ragMinRerankScore: number;
  allowedEmailDomain?: string | null;
}
