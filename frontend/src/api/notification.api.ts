/**
 * Tầng gọi API cho Chuông Thông báo nội bộ (KAN-164).
 */

import { apiRequest } from "./client";
import type { NotificationItem } from "../types/notification.types";

/** Lấy danh sách tối đa 50 thông báo mới nhất của người dùng hiện tại (GET /api/v1/notifications). */
export function listNotificationsApi(): Promise<NotificationItem[]> {
  return apiRequest<NotificationItem[]>("/notifications", {
    method: "GET",
    requiresAuth: true,
  });
}

/** Đánh dấu 1 thông báo đã đọc (POST /api/v1/notifications/{id}/read). */
export function markNotificationReadApi(id: string): Promise<void> {
  return apiRequest<void>(`/notifications/${id}/read`, {
    method: "POST",
    requiresAuth: true,
  });
}

/** Đánh dấu toàn bộ thông báo của người dùng hiện tại là đã đọc (POST /api/v1/notifications/read-all). */
export function markAllNotificationsReadApi(): Promise<void> {
  return apiRequest<void>("/notifications/read-all", {
    method: "POST",
    requiresAuth: true,
  });
}
