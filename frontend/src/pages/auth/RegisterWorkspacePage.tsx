/**
 * Màn hình Đăng ký Không gian làm việc mới (Tổ chức hoặc Cá nhân).
 *
 * Sử dụng biểu mẫu dùng chung {@link RegisterWorkspaceForm} kèm xác nhận Điều khoản dịch vụ.
 */

import { Link } from "react-router-dom";
import { AuthLayout } from "../../layouts/AuthLayout";
import { RegisterWorkspaceForm } from "../../components/auth/RegisterWorkspaceForm";

/** Trang Đăng ký Không gian làm việc mới. */
export function RegisterWorkspacePage() {
  return (
    <AuthLayout
      title="Tạo không gian làm việc"
      subtitle="Bắt đầu miễn phí với 10 GB lưu trữ và đầy đủ quyền quản trị tổ chức."
      footer={
        <p className="whitespace-nowrap text-xs sm:text-sm">
          Đã có tài khoản?{" "}
          <Link
            to="/login"
            className="font-semibold text-brand hover:text-brand-hover hover:underline transition-colors"
          >
            Đăng nhập ngay!
          </Link>
        </p>
      }
    >
      <RegisterWorkspaceForm idPrefix="reg" />
    </AuthLayout>
  );
}
