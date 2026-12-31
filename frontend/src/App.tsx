/**
 * Điểm cấu hình định tuyến (Router) và bảo vệ quyền truy cập (RBAC Route Guards) cho PulseWiki AI Frontend.
 *
 * - /login, /register: Trang công khai (tự chuyển về / nếu đã có phiên hợp lệ).
 * - /: Tổng quan Workspace trong AppShell.
 * - /admin: Trang Quản trị Công ty 5 Tab (chỉ cho COMPANY_ADMIN & DOC_OWNER).
 */

import type { ReactNode } from "react";
import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";
import { AuthProvider, useAuth } from "./hooks/useAuth";
import { AppShell } from "./layouts/AppShell";
import { LoadingState } from "./components/common/LoadingState";
import { LoginPage } from "./pages/auth/LoginPage";
import { RegisterWorkspacePage } from "./pages/auth/RegisterWorkspacePage";
import { JoinWorkspacePage } from "./pages/auth/JoinWorkspacePage";
import { WorkspaceHomePage } from "./pages/dashboard/WorkspaceHomePage";
import { CompanyAdminPage } from "./pages/admin/CompanyAdminPage";
import { DocumentsListPage } from "./pages/documents/DocumentsListPage";
import { DocumentDetailPage } from "./pages/documents/DocumentDetailPage";
import { SmartUploadPage } from "./pages/documents/SmartUploadPage";
import { AskAiPage } from "./pages/rag/AskAiPage";
import { ProposalsTriagePage } from "./pages/triage/ProposalsTriagePage";
import { HealthDashboardPage } from "./pages/health/HealthDashboardPage";
import { ProfilePage } from "./pages/profile/ProfilePage";
import { NotificationsPage } from "./pages/notifications/NotificationsPage";
import { LandingPage } from "./pages/public/LandingPage";
import type { Role } from "./types/auth.types";

/** Bảo vệ các tuyến đường yêu cầu đã đăng nhập và (tùy chọn) đúng vai trò RBAC. */
function ProtectedRoute({
  children,
  allowedRoles,
}: {
  children: ReactNode;
  allowedRoles?: Role[];
}) {
  const { user, isInitializing } = useAuth();

  if (isInitializing) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-workspace-atmosphere">
        <LoadingState message="Đang xác thực phiên làm việc..." />
      </div>
    );
  }

  if (!user) {
    return <Navigate to="/login" replace />;
  }

  if (allowedRoles && !allowedRoles.includes(user.role)) {
    return <Navigate to="/" replace />;
  }

  return <AppShell>{children}</AppShell>;
}

/** Tuyến đường trang chủ /: đã đăng nhập vào Workspace, chưa đăng nhập hiện LandingPage. */
function HomeOrLandingRoute() {
  const { user, isInitializing } = useAuth();

  if (isInitializing) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-workspace-atmosphere">
        <LoadingState message="Đang kiểm tra phiên làm việc..." />
      </div>
    );
  }

  if (!user) {
    return <LandingPage />;
  }

  return (
    <AppShell>
      <WorkspaceHomePage />
    </AppShell>
  );
}

/** Tuyến đường chỉ dành cho khách chưa đăng nhập (Đăng nhập / Đăng ký Workspace). */
function PublicOnlyRoute({ children }: { children: ReactNode }) {
  const { user, isInitializing } = useAuth();

  if (isInitializing) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-auth-atmosphere">
        <LoadingState message="Đang kiểm tra phiên đăng nhập..." />
      </div>
    );
  }

  if (user) {
    return <Navigate to="/" replace />;
  }

  return <>{children}</>;
}

/** Gốc ứng dụng PulseWiki AI. */
export function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route
            path="/login"
            element={
              <PublicOnlyRoute>
                <LoginPage />
              </PublicOnlyRoute>
            }
          />
          <Route
            path="/register"
            element={
              <PublicOnlyRoute>
                <RegisterWorkspacePage />
              </PublicOnlyRoute>
            }
          />
          <Route
            path="/join"
            element={
              <PublicOnlyRoute>
                <JoinWorkspacePage />
              </PublicOnlyRoute>
            }
          />
          <Route path="/" element={<HomeOrLandingRoute />} />
          <Route
            path="/documents"
            element={
              <ProtectedRoute>
                <DocumentsListPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/documents/:id"
            element={
              <ProtectedRoute>
                <DocumentDetailPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/idp/upload"
            element={
              <ProtectedRoute allowedRoles={["COMPANY_ADMIN", "DOC_OWNER", "EDITOR"]}>
                <SmartUploadPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/rag"
            element={
              <ProtectedRoute>
                <AskAiPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/triage"
            element={
              <ProtectedRoute allowedRoles={["COMPANY_ADMIN", "DOC_OWNER", "EDITOR"]}>
                <ProposalsTriagePage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/health"
            element={
              <ProtectedRoute allowedRoles={["COMPANY_ADMIN", "DOC_OWNER"]}>
                <HealthDashboardPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/admin"
            element={
              <ProtectedRoute allowedRoles={["COMPANY_ADMIN", "DOC_OWNER"]}>
                <CompanyAdminPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/profile"
            element={
              <ProtectedRoute>
                <ProfilePage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/notifications"
            element={
              <ProtectedRoute>
                <NotificationsPage />
              </ProtectedRoute>
            }
          />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}
