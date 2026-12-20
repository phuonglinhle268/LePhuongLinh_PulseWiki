/**
 * Dịch vụ gọi API Hỏi đáp Hybrid RAG (`POST /api/v1/rag/ask`).
 */

import { apiRequest } from "./client";
import type { RagAskRequest, RagAskResponse } from "../types/rag.types";

/** Gửi câu hỏi tiếng Việt tới Hybrid RAG và nhận câu trả lời kèm trích dẫn nguồn `[1]..[n]`. */
export function askRag(payload: RagAskRequest): Promise<RagAskResponse> {
  return apiRequest<RagAskResponse>("/rag/ask", {
    method: "POST",
    body: payload,
  });
}
