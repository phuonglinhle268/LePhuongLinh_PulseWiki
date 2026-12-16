/**
 * Các hàm kiểm tra hợp lệ đầu vào (Client-side Validation) đồng bộ 100% với quy tắc Backend:
 * - Họ tên chỉ chứa chữ cái Unicode và khoảng trắng (không chứa số hay ký tự đặc biệt).
 * - Email phải khớp định dạng ten@tenmien.com và hiển thị hướng dẫn mẫu khi nhập sai.
 * - Slug chỉ gồm chữ thường không dấu, số và dấu gạch ngang.
 */

/** Regex kiểm tra họ tên tiếng Việt: chỉ chữ cái Unicode và khoảng trắng giữa các từ. */
const FULL_NAME_REGEX = /^\s*\p{L}+(?:\s+\p{L}+)*\s*$/u;

/** Regex kiểm tra email chuẩn khớp Backend RegisterWorkspaceRequest & CreateUserRequest. */
const EMAIL_REGEX = /^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/;

/** Regex kiểm tra slug tổ chức (VD: alpha-tech). */
const SLUG_REGEX = /^[a-z0-9]+(?:-[a-z0-9]+)*$/;

/** Kiểm tra họ tên hợp lệ; trả về thông báo lỗi tiếng Việt hoặc null nếu hợp lệ. */
export function validateFullName(value: string): string | null {
  const trimmed = value.trim();
  if (!trimmed) {
    return "Họ tên không được để trống.";
  }
  if (trimmed.length < 2 || trimmed.length > 150) {
    return "Họ tên phải có từ 2 đến 150 ký tự.";
  }
  if (!FULL_NAME_REGEX.test(trimmed)) {
    return "Họ tên chỉ được chứa chữ cái và khoảng trắng, không chứa số hoặc ký tự đặc biệt (VD: Nguyễn Minh Quân).";
  }
  return null;
}

/** Kiểm tra email hợp lệ; trả về thông báo kèm định dạng mẫu nếu sai. */
export function validateEmail(value: string): string | null {
  const trimmed = value.trim();
  if (!trimmed) {
    return "Email không được để trống.";
  }
  if (trimmed.length > 180) {
    return "Email tối đa 180 ký tự.";
  }
  if (!EMAIL_REGEX.test(trimmed)) {
    return "Email không đúng định dạng. Vui lòng nhập theo mẫu: ten@tenmien.com (VD: nguyen.an@congty.vn).";
  }
  return null;
}

/** Kiểm tra mật khẩu mới (tối thiểu 8 ký tự). */
export function validatePassword(value: string): string | null {
  if (!value) {
    return "Mật khẩu không được để trống.";
  }
  if (value.length < 8 || value.length > 128) {
    return "Mật khẩu phải có từ 8 đến 128 ký tự.";
  }
  return null;
}

/** Kiểm tra slug tùy chọn khi tạo Workspace. */
export function validateOptionalSlug(value: string): string | null {
  const trimmed = value.trim();
  if (!trimmed) {
    return null;
  }
  if (trimmed.length < 3 || trimmed.length > 100) {
    return "Slug phải có từ 3 đến 100 ký tự.";
  }
  if (!SLUG_REGEX.test(trimmed)) {
    return "Slug chỉ gồm chữ thường không dấu, số và dấu gạch ngang (VD: cong-ty-anh-duong).";
  }
  return null;
}
