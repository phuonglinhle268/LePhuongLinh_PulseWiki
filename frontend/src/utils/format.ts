/**
 * Các hàm định dạng ngày giờ (múi giờ Việt Nam Asia/Ho_Chi_Minh), nhãn vai trò,
 * mã hành động Nhật ký Kiểm toán và đơn vị tiền tệ VNĐ thân thiện với người dùng cuối.
 */

import type { PiiPolicy, Role, UserStatus } from "../types/auth.types";
import type { PiiActionTaken, PiiType } from "../types/audit.types";

/** Định dạng thời điểm ISO-8601 UTC sang giờ Việt Nam dễ đọc. */
export function formatDateTimeVn(isoString: string | null | undefined): string {
  if (!isoString) {
    return "—";
  }
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) {
    return isoString;
  }
  return new Intl.DateTimeFormat("vi-VN", {
    timeZone: "Asia/Ho_Chi_Minh",
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hour12: false,
  }).format(date);
}

/** Định dạng ngày ngắn (DD/MM/YYYY) theo giờ Việt Nam. */
export function formatDateVn(isoString: string | null | undefined): string {
  if (!isoString) {
    return "—";
  }
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) {
    return isoString;
  }
  return new Intl.DateTimeFormat("vi-VN", {
    timeZone: "Asia/Ho_Chi_Minh",
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  }).format(date);
}

/** Định dạng số tiền VNĐ (VD: 590.000 đ). */
export function formatVnd(amount: number): string {
  if (amount <= 0) {
    return "Miễn phí";
  }
  return `${new Intl.NumberFormat("vi-VN").format(amount)} đ`;
}

/** Nhãn tiếng Việt dễ hiểu cho từng vai trò RBAC. */
export const ROLE_LABELS: Record<Role, string> = {
  SYSTEM_ADMIN: "Quản trị Nền tảng",
  COMPANY_ADMIN: "Quản trị Công ty",
  DOC_OWNER: "Chủ tài liệu (Doc Owner)",
  EDITOR: "Biên tập viên",
  VIEWER: "Người xem",
};

/** Nhãn tiếng Việt cho trạng thái người dùng. */
export const USER_STATUS_LABELS: Record<UserStatus, string> = {
  ACTIVE: "Đang hoạt động",
  DEACTIVATED: "Đã vô hiệu hóa",
  PENDING_APPROVAL: "Chờ phê duyệt",
};

/** Mô tả thân thiện cho 3 chính sách bảo vệ dữ liệu nhạy cảm PII. */
export const PII_POLICY_META: Record<
  PiiPolicy,
  { badge: string; title: string; shortLabel: string; description: string }
> = {
  MASK_BEFORE_AI: {
    badge: "Khuyên dùng",
    title: "Che mờ tự động trước khi gửi AI",
    shortLabel: "Che mờ tự động",
    description:
      "Tự động thay thế CCCD, SĐT, Email cá nhân, STK và MST bằng nhãn ẩn danh ngay tại máy chủ trước khi AI xử lý.",
  },
  BLOCK: {
    badge: "Bảo vệ tối đa",
    title: "Chặn tuyệt đối khi phát hiện PII / Bảng lương",
    shortLabel: "Chặn tải lên",
    description:
      "Từ chối ngay mọi tài liệu chứa dữ liệu nhạy cảm hoặc bảng lương cá nhân và chỉ báo số dòng cần rà soát, không lưu trữ.",
  },
  RESTRICTED_NO_AI: {
    badge: "Lưu nội bộ",
    title: "Đánh dấu Mật & không dùng cho AI",
    shortLabel: "Tài liệu Mật (Tắt AI)",
    description:
      "Cho phép lưu trữ nội bộ ở chế độ hạn chế người xem và tách biệt hoàn toàn khỏi hệ thống hỏi đáp AI.",
  },
};

/** Nhãn hiển thị cho hành động bảo vệ PII đã thực thi. */
export const PII_ACTION_LABELS: Record<PiiActionTaken, string> = {
  NONE: "An toàn — Không phát hiện dữ liệu nhạy cảm",
  BLOCKED: "Đã chặn tài liệu",
  MASKED: "Đã che mờ dữ liệu nhạy cảm",
  RESTRICTED_NO_AI: "Đánh dấu Mật & tách khỏi AI",
};

/** Nhãn hiển thị cho từng loại cờ PII. */
export const PII_TYPE_LABELS: Record<PiiType, string> = {
  CCCD: "CCCD (12 số)",
  CMND: "CMND (9 số)",
  PHONE_VN: "Số điện thoại VN",
  PERSONAL_EMAIL: "Email cá nhân",
  BANK_ACCOUNT: "Số tài khoản NH",
  TAX_ID_VN: "Mã số thuế",
  PERSONAL_SALARY: "Bảng lương / Thu nhập",
};

/** Nhãn tiếng Việt cho các mã hành động Nhật ký Kiểm toán thực tế từ Backend. */
export const AUDIT_ACTION_LABELS: Record<string, string> = {
  LOGIN: "Đăng nhập thành công",
  LOGIN_FAILED: "Đăng nhập thất bại",
  LOGIN_LOCKED: "Khóa tạm tài khoản (nhập sai nhiều lần)",
  CHANGE_PASSWORD: "Đổi mật khẩu tài khoản",
  REGISTER_WORKSPACE: "Khởi tạo không gian làm việc",
  CREATE_DEPARTMENT: "Tạo phòng ban mới",
  UPDATE_DEPARTMENT: "Cập nhật phòng ban",
  DELETE_DEPARTMENT: "Xóa phòng ban",
  CREATE_USER: "Thêm thành viên mới",
  UPDATE_USER_ACCESS: "Cập nhật vai trò / phòng ban",
  DEACTIVATE_USER: "Vô hiệu hóa & thu hồi quyền thành viên",
  UPDATE_ORG_SETTINGS: "Cập nhật chính sách tổ chức",
};

/** Lấy nhãn hiển thị thân thiện cho mã action trong Nhật ký Kiểm toán. */
export function formatAuditAction(action: string): string {
  return AUDIT_ACTION_LABELS[action] ?? action;
}

/** Tạo chữ viết tắt 1–2 ký tự cho avatar từ họ tên tiếng Việt. */
export function getInitials(fullName: string | null | undefined): string {
  if (!fullName || !fullName.trim()) {
    return "PW";
  }
  const parts = fullName.trim().split(/\s+/);
  if (parts.length === 1) {
    return parts[0].slice(0, 2).toUpperCase();
  }
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}
