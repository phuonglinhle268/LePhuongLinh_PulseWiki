/**
 * Điểm cấu hình định tuyến cơ bản cho khung AppShell & Tổng quan Workspace (KAN-49).
 */

import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";
import { AuthProvider, useAuth } from "./hooks/useAuth";
import { AppShell } from "./layouts/AppShell";
import { LoadingState } from "./components/common/LoadingState";
import { WorkspaceHomePage } from "./pages/dashboard/WorkspaceHomePage";

/** Màn hình bảo vệ cơ bản cho khung AppShell trước khi nối trang Đăng nhập (KAN-50). */
function WorkspaceShellView() {
  const { user, isInitializing } = useAuth();

  if (isInitializing) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-workspace-atmosphere">
        <LoadingState message="Đang xác thực phiên làm việc..." />
      </div>
    );
  }

  if (!user) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-auth-atmosphere p-6 text-center">
        <div className="max-w-md rounded-2xl bg-white/95 border border-line p-8 shadow-lg space-y-2">
          <h1 className="text-xl font-bold text-ink">PulseWiki.ai</h1>
          <p className="text-sm text-ink-muted">
            Vui lòng đăng nhập để truy cập không gian tri thức nội bộ.
          </p>
        </div>
      </div>
    );
  }

  return (
    <AppShell>
      <WorkspaceHomePage />
    </AppShell>
  );
}

/** Gốc ứng dụng PulseWiki AI. */
export function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route path="/" element={<WorkspaceShellView />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}
