/**
 * Dịch vụ gọi API quy trình Smart Upload IDP 2 bước (Phân tích -> Xác nhận lưu).
 */

import { apiRequest } from "./client";
import type {
  IdpAnalyzeResponse,
  IdpCommitRequest,
  IdpCommitResponse,
} from "../types/document.types";

/**
 * Bước 1: Tải tệp lên để kiểm tra định dạng, trích xuất nội dung, quét PII và phát hiện tài liệu cũ.
 */
export function analyzeIdpUpload(
  file: File,
  departmentId: string,
  sensitiveDeclared: boolean
): Promise<IdpAnalyzeResponse> {
  const formData = new FormData();
  formData.append("file", file);
  formData.append("departmentId", departmentId);
  formData.append("sensitiveDeclared", String(sensitiveDeclared));

  return apiRequest<IdpAnalyzeResponse>("/idp/analyze", {
    method: "POST",
    body: formData,
  });
}

/**
 * Bước 2: Xác nhận lưu tài liệu mới hoặc cập nhật phiên bản mới kèm lập chỉ mục AI.
 */
export function commitIdpUpload(payload: IdpCommitRequest): Promise<IdpCommitResponse> {
  return apiRequest<IdpCommitResponse>("/idp/commit", {
    method: "POST",
    body: payload,
  });
}
