/**
 * Dịch vụ gọi API Quản trị Chất lượng Tri thức: Change Proposals, Check Impact, Health Dashboard, Notifications & Knowledge Gaps.
 */

import { apiRequest } from "./client";
import type {
  ApproveProposalPayload,
  BatchApprovePayload,
  BatchApproveResponse,
  ChangeProposalItem,
  CheckImpactPayload,
  CheckImpactResponse,
  HealthDashboardResponse,
  KnowledgeGapItem,
  NotificationItem,
  ProposalStatus,
  RejectProposalPayload,
} from "../types/quality.types";

/** Lấy danh sách đề xuất thay đổi theo trạng thái (mặc định PENDING). */
export function listChangeProposals(status: ProposalStatus = "PENDING"): Promise<ChangeProposalItem[]> {
  return apiRequest<ChangeProposalItem[]>(`/change-proposals?status=${status}`);
}

/** Phê duyệt (hoặc chỉnh sửa & phê duyệt) một đề xuất thay đổi. */
export function approveChangeProposal(
  proposalId: string,
  payload: ApproveProposalPayload = {}
): Promise<ChangeProposalItem> {
  return apiRequest<ChangeProposalItem>(`/change-proposals/${proposalId}/approve`, {
    method: "POST",
    body: payload,
  });
}

/** Duyệt hàng loạt danh sách đề xuất thay đổi. */
export function batchApproveProposals(payload: BatchApprovePayload): Promise<BatchApproveResponse> {
  return apiRequest<BatchApproveResponse>("/triage/batch-approve", {
    method: "POST",
    body: payload,
  });
}

/** Từ chối một đề xuất thay đổi (bắt buộc lý do >= 10 ký tự). */
export function rejectChangeProposal(
  proposalId: string,
  payload: RejectProposalPayload
): Promise<ChangeProposalItem> {
  return apiRequest<ChangeProposalItem>(`/change-proposals/${proposalId}/reject`, {
    method: "POST",
    body: payload,
  });
}

/** Tái đối chiếu đề xuất đang STALE lên phiên bản hiện hành mới nhất. */
export function recheckChangeProposal(proposalId: string): Promise<ChangeProposalItem> {
  return apiRequest<ChangeProposalItem>(`/change-proposals/${proposalId}/recheck`, {
    method: "POST",
  });
}

/** Quét tác động mâu thuẫn từ nội dung thay đổi mới hoặc tài liệu nguồn. */
export function checkImpact(payload: CheckImpactPayload): Promise<CheckImpactResponse> {
  return apiRequest<CheckImpactResponse>("/quality/check-impact", {
    method: "POST",
    body: payload,
  });
}

/** Lấy số liệu Health Dashboard thời gian thực. */
export function getHealthDashboard(): Promise<HealthDashboardResponse> {
  return apiRequest<HealthDashboardResponse>("/dashboard/health");
}

/** Lấy danh sách thông báo của người dùng hiện tại. */
export function listNotifications(): Promise<NotificationItem[]> {
  return apiRequest<NotificationItem[]>("/notifications");
}

/** Đánh dấu thông báo đã đọc. */
export function markNotificationRead(notificationId: string): Promise<void> {
  return apiRequest<void>(`/notifications/${notificationId}/read`, { method: "POST" });
}

/** Lấy danh sách Knowledge Gap theo trạng thái. */
export function listKnowledgeGaps(status: "OPEN" | "RESOLVED" | "DISMISSED" = "OPEN"): Promise<KnowledgeGapItem[]> {
  return apiRequest<KnowledgeGapItem[]>(`/knowledge-gaps?status=${status}`);
}

/** Đánh dấu Knowledge Gap đã được giải quyết bằng một tài liệu. */
export function resolveKnowledgeGap(gapId: string, resolvedDocumentId: string): Promise<KnowledgeGapItem> {
  return apiRequest<KnowledgeGapItem>(`/knowledge-gaps/${gapId}/resolve`, {
    method: "POST",
    body: { resolvedDocumentId },
  });
}

/** Đóng Knowledge Gap kèm lý do. */
export function dismissKnowledgeGap(gapId: string, reason: string): Promise<KnowledgeGapItem> {
  return apiRequest<KnowledgeGapItem>(`/knowledge-gaps/${gapId}/dismiss`, {
    method: "POST",
    body: { reason },
  });
}
