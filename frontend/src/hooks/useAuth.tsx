/**
 * AuthContext & hook useAuth quản lý toàn bộ trạng thái đăng nhập, thông tin tổ chức
 * và cây phòng ban cố định trên Sidebar.
 */

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import {
  clearAuthTokens,
  getAccessToken,
  registerSessionRevokedListener,
  saveAuthTokens,
  saveRememberedEmail,
} from "../api/client";
import { fetchMeApi, loginApi, registerWorkspaceApi } from "../api/auth.api";
import { getOrgSettingsApi, listDepartmentsApi } from "../api/org.api";
import type {
  LoginRequest,
  RegisterWorkspaceRequest,
  RegisterWorkspaceResponse,
  UserProfile,
} from "../types/auth.types";
import type { Department, OrgSettings } from "../types/org.types";

interface AuthContextValue {
  /** Thông tin người dùng hiện tại (null nếu chưa đăng nhập). */
  user: UserProfile | null;
  /** Cấu hình tổ chức hiện tại. */
  orgSettings: OrgSettings | null;
  /** Danh sách phòng ban cố định hiển thị ở Sidebar & bộ lọc. */
  departments: Department[];
  /** Đang khôi phục phiên khi mới tải trang. */
  isInitializing: boolean;
  /** Thông báo lý do phiên bị tự động đăng xuất (hiển thị trên trang Đăng nhập). */
  sessionNotice: string | null;
  /** Xóa thông báo phiên sau khi người dùng đã đọc. */
  clearSessionNotice: () => void;
  /** Đăng nhập với tùy chọn ghi nhớ phiên cho lần sau. */
  login: (payload: LoginRequest, rememberMe?: boolean) => Promise<UserProfile>;
  /** Đăng ký Workspace mới và đưa người dùng thẳng vào phiên làm việc. */
  registerWorkspace: (
    payload: RegisterWorkspaceRequest
  ) => Promise<RegisterWorkspaceResponse>;
  /** Đăng xuất sạch phiên và xóa trạng thái trong bộ nhớ. */
  logout: (noticeMessage?: string) => void;
  /** Tải lại cây phòng ban sau khi thêm/sửa/xóa ở trang Quản trị. */
  refreshDepartments: () => Promise<void>;
  /** Tải lại cấu hình công ty sau khi cập nhật ở Tab Chính sách bảo mật. */
  refreshOrgSettings: () => Promise<void>;
  /** Đồng bộ họ tên và ảnh đại diện mới vào state phiên hiện tại sau khi cập nhật ở /profile. */
  updateUserProfile: (patch: { fullName?: string; avatarUrl?: string | null }) => void;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

/** Provider bọc toàn bộ cây ứng dụng để chia sẻ phiên đăng nhập và dữ liệu tổ chức. */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserProfile | null>(null);
  const [orgSettings, setOrgSettings] = useState<OrgSettings | null>(null);
  const [departments, setDepartments] = useState<Department[]>([]);
  const [isInitializing, setIsInitializing] = useState<boolean>(true);
  const [sessionNotice, setSessionNotice] = useState<string | null>(null);

  /** Tải song song cấu hình công ty và danh sách phòng ban. */
  const loadWorkspaceContext = useCallback(async (profile: UserProfile) => {
    if (profile.role === "SYSTEM_ADMIN" || !profile.orgId) {
      setOrgSettings(null);
      setDepartments([]);
      return;
    }

    const [settingsRes, deptsRes] = await Promise.allSettled([
      getOrgSettingsApi(),
      listDepartmentsApi(),
    ]);

    if (settingsRes.status === "fulfilled") {
      setOrgSettings(settingsRes.value);
    } else {
      setOrgSettings(null);
    }

    if (deptsRes.status === "fulfilled") {
      setDepartments(deptsRes.value);
    } else {
      setDepartments([]);
    }
  }, []);

  /** Đăng xuất an toàn, dọn sạch bộ nhớ trình duyệt và state. */
  const logout = useCallback((noticeMessage?: string) => {
    clearAuthTokens();
    setUser(null);
    setOrgSettings(null);
    setDepartments([]);
    if (noticeMessage) {
      setSessionNotice(noticeMessage);
    }
  }, []);

  useEffect(() => {
    registerSessionRevokedListener((reason) => {
      logout(reason);
    });
    return () => {
      registerSessionRevokedListener(null);
    };
  }, [logout]);

  // Khôi phục phiên đăng nhập khi mở lại trình duyệt hoặc tải lại trang
  useEffect(() => {
    let active = true;

    async function bootstrapSession() {
      const existingToken = getAccessToken();
      if (!existingToken) {
        if (active) {
          setIsInitializing(false);
        }
        return;
      }

      try {
        const profile = await fetchMeApi();
        if (!active) return;
        setUser(profile);
        await loadWorkspaceContext(profile);
      } catch {
        if (active) {
          clearAuthTokens();
          setUser(null);
          setOrgSettings(null);
          setDepartments([]);
        }
      } finally {
        if (active) {
          setIsInitializing(false);
        }
      }
    }

    void bootstrapSession();

    return () => {
      active = false;
    };
  }, [loadWorkspaceContext]);

  const login = useCallback(
    async (payload: LoginRequest, rememberMe = true): Promise<UserProfile> => {
      const res = await loginApi(payload);
      saveAuthTokens(res.accessToken, res.refreshToken, rememberMe);
      saveRememberedEmail(rememberMe ? payload.email : null);
      setSessionNotice(null);
      setUser(res.user);
      await loadWorkspaceContext(res.user);
      return res.user;
    },
    [loadWorkspaceContext]
  );

  const registerWorkspace = useCallback(
    async (payload: RegisterWorkspaceRequest): Promise<RegisterWorkspaceResponse> => {
      const res = await registerWorkspaceApi(payload);
      saveAuthTokens(res.accessToken, res.refreshToken, true);
      saveRememberedEmail(payload.email);
      setSessionNotice(null);
      setUser(res.user);
      await loadWorkspaceContext(res.user);
      return res;
    },
    [loadWorkspaceContext]
  );

  const refreshDepartments = useCallback(async () => {
    if (!user || user.role === "SYSTEM_ADMIN") return;
    const list = await listDepartmentsApi();
    setDepartments(list);
  }, [user]);

  const refreshOrgSettings = useCallback(async () => {
    if (!user || user.role === "SYSTEM_ADMIN") return;
    const settings = await getOrgSettingsApi();
    setOrgSettings(settings);
  }, [user]);

  const clearSessionNotice = useCallback(() => {
    setSessionNotice(null);
  }, []);

  const updateUserProfile = useCallback(
    (patch: { fullName?: string; avatarUrl?: string | null }) => {
      setUser((prev) => (prev ? { ...prev, ...patch } : null));
    },
    []
  );

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      orgSettings,
      departments,
      isInitializing,
      sessionNotice,
      clearSessionNotice,
      login,
      registerWorkspace,
      logout,
      refreshDepartments,
      refreshOrgSettings,
      updateUserProfile,
    }),
    [
      user,
      orgSettings,
      departments,
      isInitializing,
      sessionNotice,
      clearSessionNotice,
      login,
      registerWorkspace,
      logout,
      refreshDepartments,
      refreshOrgSettings,
      updateUserProfile,
    ]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

/** Hook truy cập ngữ cảnh xác thực & tổ chức hiện tại. */
export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAuth phải được gọi bên trong AuthProvider.");
  }
  return ctx;
}
