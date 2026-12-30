/**
 * Định nghĩa các kiểu dữ liệu cho phân hệ Xác thực & Phiên làm việc (KAN-15, KAN-16, KAN-50).
 */

/** Vai trò người dùng theo mô hình RBAC của PulseWiki AI (SRS v3.0). */
export type Role =
  | "SYSTEM_ADMIN"
  | "COMPANY_ADMIN"
  | "DOC_OWNER"
  | "EDITOR"
  | "VIEWER";

/** Trạng thái hoạt động của tài khoản trong tổ chức (khớp UserStatus enum ở Backend). */
export type UserStatus = "ACTIVE" | "DEACTIVATED" | "PENDING_APPROVAL";

/** Loại không gian làm việc khi đăng ký mới (Self-Service Onboarding). */
export type WorkspaceType = "ORGANIZATION" | "PERSONAL";

/** 3 chính sách xử lý dữ liệu nhạy cảm Pre-LLM PII (UC-20 / BR-DATA-01). */
export type PiiPolicy = "BLOCK" | "MASK_BEFORE_AI" | "RESTRICTED_NO_AI";

/** Thông tin hồ sơ người dùng đang đăng nhập trả về từ JWT /api/v1/auth/me. */
export interface UserProfile {
  id: string;
  orgId: string | null;
  email: string;
  fullName: string;
  role: Role;
  departmentIds: string[];
  avatarUrl?: string | null;
}

/** Kết quả đăng nhập hoặc làm mới phiên (Access Token + Refresh Token). */
export interface AuthTokenResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  user: UserProfile;
}

/** Tóm tắt không gian làm việc vừa khởi tạo thành công ở luồng đăng ký mới. */
export interface WorkspaceSummary {
  id: string;
  name: string;
  slug: string;
  workspaceType: WorkspaceType;
  joinCode: string;
  planCode: string;
  defaultDepartmentId: string;
  defaultDepartmentName: string;
}

/** Kết quả trả về khi tạo Workspace mới thành công (HTTP 201 Created). */
export interface RegisterWorkspaceResponse extends AuthTokenResponse {
  workspace: WorkspaceSummary;
}

/** Dữ liệu gửi lên POST /api/v1/auth/login. */
export interface LoginRequest {
  email: string;
  password: string;
}

/** Dữ liệu gửi lên POST /api/v1/auth/register-workspace. */
export interface RegisterWorkspaceRequest {
  fullName: string;
  email: string;
  password: string;
  workspaceName: string;
  workspaceSlug?: string;
  workspaceType: WorkspaceType;
}

/** Dữ liệu gửi lên POST /api/v1/auth/change-password. */
export interface ChangePasswordRequest {
  currentPassword: string;
  newPassword: string;
}

/** Kết quả đổi mật khẩu thành công (tokenVersion tăng để vô hiệu hóa JWT cũ). */
export interface ChangePasswordResponse {
  message: string;
  tokenVersion: number;
}
