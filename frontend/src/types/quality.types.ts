/**
 * Kiểu dữ liệu TypeScript cho phân hệ Quản trị Chất lượng Tri thức & Gói cước (M6/M8: KAN-54, KAN-55).
 */

export type ProposalType = "CONFLICT" | "OUTDATED" | "UPDATE_SUGGESTION";
export type ProposalStatus = "PENDING" | "APPROVED" | "REJECTED" | "STALE" | "CANCELLED";

export interface ChangeProposalItem {
  id: string;
  documentId: string;
  documentTitle: string;
  baseVersionId: string;
  sourceDocumentId: string | null;
  proposalType: ProposalType;
  reason: string;
  diffBefore: string;
  diffAfter: string;
  status: ProposalStatus;
  lockVersion: number;
  reviewedBy: string | null;
  reviewNote: string | null;
  createdAt: string;
  reviewedAt: string | null;
}

export interface ApproveProposalPayload {
  expectedLockVersion?: number;
  editedContent?: string | null;
  reviewNote?: string | null;
}

export interface RejectProposalPayload {
  reviewNote: string;
  expectedLockVersion?: number;
}

export interface BatchApprovePayload {
  proposalIds: string[];
  reviewNote?: string;
}

export interface BatchApproveResponse {
  approvedIds: string[];
  skipped: {
    proposalId: string;
    errorCode: string;
    message: string;
  }[];
}

export interface CheckImpactPayload {
  sourceDocumentId?: string | null;
  sourceTitle?: string | null;
  sourceText?: string | null;
}

export interface CheckImpactResponse {
  scannedDocumentsCount: number;
  proposals: {
    proposalId: string;
    documentId: string;
    documentTitle: string;
    proposalType: ProposalType;
    status: ProposalStatus;
    reason: string;
    updatedExisting: boolean;
  }[];
}

export interface FailedIndexDocumentItem {
  id: string;
  title: string;
  indexStatus: string;
  updatedAt: string;
}

export interface HealthDashboardResponse {
  totalActiveDocuments: number;
  verifiedDocuments: number;
  verifiedPercentage: number;
  pendingProposalsCount: number;
  needsReviewCount: number;
  conflictCount: number;
  openKnowledgeGapsCount: number;
  failedIndexDocuments: FailedIndexDocumentItem[];
}

export interface NotificationItem {
  id: string;
  type: string;
  title: string;
  targetId: string | null;
  isRead: boolean;
  createdAt: string;
}

export interface KnowledgeGapItem {
  id: string;
  departmentId: string | null;
  question: string;
  frequency: number;
  status: "OPEN" | "RESOLVED" | "DISMISSED";
  resolvedDocumentId: string | null;
  dismissReason: string | null;
  createdAt: string;
}
