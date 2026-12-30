/**
 * Dịch vụ gọi API Kho tài liệu Wiki, Phiên bản, Tải file gốc, Gắn cờ và Retry Index.
 */

import { apiDownloadBlob, apiRequest } from "./client";
import type { PagedResponse } from "../types/common.types";
import type {
  DocumentAiSummaryResponse,
  DocumentCompareResponse,
} from "../types/rag.types";
import type {
  AclEntryPayload,
  CreateDocumentPayload,
  DocumentAclEntry,
  DocumentDetail,
  DocumentStatus,
  DocumentSummary,
  DocumentVersionItem,
  FlagDocumentPayload,
  FlagDocumentResponse,
  PublishNewVersionPayload,
  RetryIndexResponse,
  ShareCandidate,
  UpdateDocumentPayload,
} from "../types/document.types";

export interface DocumentListQuery {
  departmentId?: string;
  status?: DocumentStatus | "";
  search?: string;
  page?: number;
  size?: number;
}

/** Lấy danh sách tài liệu có phân trang và lọc theo phòng ban / trạng thái / từ khóa. */
export function listDocuments(query: DocumentListQuery = {}): Promise<PagedResponse<DocumentSummary>> {
  const params = new URLSearchParams();
  if (query.departmentId) params.set("departmentId", query.departmentId);
  if (query.status) params.set("status", query.status);
  if (query.search && query.search.trim()) params.set("q", query.search.trim());
  params.set("page", String(query.page ?? 0));
  params.set("size", String(query.size ?? 20));
  return apiRequest<PagedResponse<DocumentSummary>>(`/documents?${params.toString()}`);
}

/** Lấy chi tiết một tài liệu Wiki kèm nội dung phiên bản hiện hành. */
export function getDocumentDetail(documentId: string): Promise<DocumentDetail> {
  return apiRequest<DocumentDetail>(`/documents/${documentId}`);
}

/** Tạo tài liệu Wiki mới. */
export function createDocument(payload: CreateDocumentPayload): Promise<DocumentDetail> {
  return apiRequest<DocumentDetail>("/documents", { method: "POST", body: payload });
}

/** Cập nhật nội dung/metadata tài liệu (có kiểm tra lockVersion chống ghi đè). */
export function updateDocument(
  documentId: string,
  payload: UpdateDocumentPayload
): Promise<DocumentDetail> {
  return apiRequest<DocumentDetail>(`/documents/${documentId}`, { method: "PUT", body: payload });
}

/** Lấy lịch sử toàn bộ phiên bản của tài liệu. */
export function listDocumentVersions(documentId: string): Promise<DocumentVersionItem[]> {
  return apiRequest<DocumentVersionItem[]>(`/documents/${documentId}/versions`);
}

/** Phát hành phiên bản mới (CURRENT hoặc DRAFT). */
export function createNewDocumentVersion(
  documentId: string,
  payload: PublishNewVersionPayload
): Promise<DocumentVersionItem> {
  return apiRequest<DocumentVersionItem>(`/documents/${documentId}/versions`, {
    method: "POST",
    body: payload,
  });
}

/** Xác nhận / xuất bản tài liệu. */
export function verifyDocument(documentId: string): Promise<DocumentDetail> {
  return apiRequest<DocumentDetail>(`/documents/${documentId}/verify`, { method: "POST" });
}

/** Khôi phục nội dung từ phiên bản cũ (sinh phiên bản mới CURRENT). */
export function rollbackDocumentVersion(
  documentId: string,
  targetVersionId: string,
  expectedLockVersion: number
): Promise<DocumentDetail> {
  return apiRequest<DocumentDetail>(`/documents/${documentId}/rollback`, {
    method: "POST",
    body: { targetVersionId, expectedLockVersion },
  });
}

/** Lưu trữ tài liệu (Archive). */
export function archiveDocument(documentId: string): Promise<DocumentDetail> {
  return apiRequest<DocumentDetail>(`/documents/${documentId}/archive`, { method: "POST" });
}

/** Khôi phục tài liệu đang lưu trữ. */
export function restoreDocument(documentId: string): Promise<DocumentDetail> {
  return apiRequest<DocumentDetail>(`/documents/${documentId}/restore`, { method: "POST" });
}

/** Xóa mềm tài liệu. */
export function softDeleteDocument(documentId: string): Promise<void> {
  return apiRequest<void>(`/documents/${documentId}`, { method: "DELETE" });
}

/** Gắn cờ báo lỗi / hết hạn cho tài liệu. */
export function flagDocument(
  documentId: string,
  payload: FlagDocumentPayload
): Promise<FlagDocumentResponse> {
  return apiRequest<FlagDocumentResponse>(`/documents/${documentId}/flag`, {
    method: "POST",
    body: payload,
  });
}

/** Chạy lại lập chỉ mục Vector AI khi tài liệu ở trạng thái FAILED/PENDING. */
export function retryDocumentIndex(documentId: string): Promise<RetryIndexResponse> {
  return apiRequest<RetryIndexResponse>(`/documents/${documentId}/retry-index`, {
    method: "POST",
  });
}

/** Tải xuống tệp gốc của phiên bản hiện hành hoặc một phiên bản lịch sử. */
export function downloadDocumentFile(
  documentId: string,
  versionId?: string,
  fallbackName = "tai-lieu"
): Promise<void> {
  const path = versionId
    ? `/documents/${documentId}/versions/${versionId}/file`
    : `/documents/${documentId}/file`;
  return apiDownloadBlob(path, fallbackName);
}

/** Lấy danh sách thành viên cùng tổ chức để chia sẻ quyền document_acl. */
export function listShareCandidates(): Promise<ShareCandidate[]> {
  return apiRequest<ShareCandidate[]>("/documents/share-candidates");
}

/** Cập nhật toàn bộ danh sách chia sẻ tường minh document_acl cho tài liệu. */
export function updateDocumentAcl(
  documentId: string,
  entries: AclEntryPayload[]
): Promise<DocumentAclEntry[]> {
  return apiRequest<DocumentAclEntry[]>(`/documents/${documentId}/acl`, {
    method: "PUT",
    body: { entries },
  });
}

/** Tóm tắt tài liệu bằng AI (ưu tiên cache `ai_summary`). */
export function summarizeDocument(
  documentId: string,
  versionId?: string
): Promise<DocumentAiSummaryResponse> {
  const query = versionId ? `?versionId=${encodeURIComponent(versionId)}` : "";
  return apiRequest<DocumentAiSummaryResponse>(`/documents/${documentId}/summarize${query}`, {
    method: "POST",
  });
}

/** So sánh 2 phiên bản tài liệu (Line-level Diff cục bộ + Semantic Diff AI). */
export function compareDocumentVersions(
  documentId: string,
  fromVersionId: string,
  toVersionId: string
): Promise<DocumentCompareResponse> {
  const params = new URLSearchParams({ fromVersionId, toVersionId });
  return apiRequest<DocumentCompareResponse>(`/documents/${documentId}/compare?${params.toString()}`);
}
