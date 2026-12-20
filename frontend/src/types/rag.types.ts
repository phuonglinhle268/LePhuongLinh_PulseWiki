/**
 * Kiểu dữ liệu TypeScript cho phân hệ Hỏi đáp Hybrid RAG, Tóm tắt AI & So sánh phiên bản (M4/M5).
 */

export type RagDocTypeFilter =
  | "SOP"
  | "POLICY"
  | "CONTRACT"
  | "MEETING_NOTE"
  | "DECISION"
  | "ANNOUNCEMENT"
  | "SCHEDULE"
  | "OTHER";

export interface RagAskRequest {
  question: string;
  departmentId?: string | null;
  docType?: RagDocTypeFilter | null;
}

export interface RagCitation {
  index: number;
  documentId: string;
  versionId: string;
  title: string;
  versionLabel: string;
  pageNumber: number;
  sectionTitle: string | null;
  snippet: string;
  status: string;
  statusWarning: string | null;
  score: number;
}

export interface RagAskResponse {
  answer: string;
  citations: RagCitation[];
  fallbackMode: string | null;
  knowledgeGapId: string | null;
  hasSufficientEvidence: boolean;
}

export interface DocumentAiSummaryResponse {
  documentId: string;
  versionId: string;
  versionLabel: string;
  summary: string;
  cached: boolean;
}

export type DiffChangeType = "UNCHANGED" | "ADDED" | "REMOVED";

export interface DiffLineItem {
  type: DiffChangeType;
  lineNumberFrom: number | null;
  lineNumberTo: number | null;
  content: string;
}

export interface DocumentCompareResponse {
  documentId: string;
  fromVersionId: string;
  fromVersionLabel: string;
  toVersionId: string;
  toVersionLabel: string;
  addedLines: number;
  removedLines: number;
  lineDiffs: DiffLineItem[];
  semanticSummary: string | null;
  semanticDiffNote: string | null;
}
