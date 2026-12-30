/**
 * Kiểu dữ liệu cho Chuông Thông báo trên AppShell (KAN-164).
 */

/** Một mục thông báo trả về từ GET /api/v1/notifications. */
export interface NotificationItem {
  id: string;
  type: string;
  title: string;
  targetId: string | null;
  isRead: boolean;
  createdAt: string;
}
