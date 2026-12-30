/**
 * Kiểu dữ liệu cho phân hệ Tài liệu Wiki, Phiên bản & Smart Upload IDP.
 */

import type { PiiFlag, PiiScanResult } from "./audit.types";
import type { Role } from "./auth.types";

export type DocType = "POLICY" | "SOP" | "TEMPLATE" | "GUIDE" | "OTHER";
export type DocumentStatus = "DRAFT" | "VERIFIED" | "NEEDS_REVIEW" | "ARCHIVED" | "DELETED";
export type SecurityLevel = "PUBLIC_ORG" | "DEPARTMENT" | "RESTRICTED";
export type IndexStatus = "PENDING" | "INDEXED" | "FAILED" | "SKIPPED";
export type VersionStatus = "DRAFT" | "CURRENT" | "SUPERSEDED";
export type FlagType = "OUTDATED" | "CONFLICT" | "MISSING_INFO" | "OTHER";
export type IdpCommitAction = "CREATE_NEW" | "UPDATE_VERSION";

export type AclGranteeType = "USER" | "DEPARTMENT";
export type AclPermission = "READ" | "EDIT";

export interface DocumentAclEntry {
  id: string;
  granteeType: AclGranteeType;
  granteeId: string;
  permission: AclPermission;
}

export interface AclEntryPayload {
  granteeType: AclGranteeType;
  granteeId: string;
  permission: AclPermission;
}

export interface ShareCandidate {
  id: string;
  fullName: string;
  email: string;
  role: Role;
}

export interface DocumentSummary {
  id: string;
  orgId: string;
  departmentId: string;
  ownerId: string;
  currentVersionId: string | null;
  versionLabel: string | null;
  title: string;
  docType: DocType;
  status: DocumentStatus;
  securityLevel: SecurityLevel;
  aiIndexable: boolean;
  indexStatus: IndexStatus;
  effectiveDate: string | null;
  expiryDate: string | null;
  lockVersion: number;
  tags: string[];
  updatedAt: string;
}

export interface DocumentDetail {
  id: string;
  orgId: string;
  departmentId: string;
  ownerId: string;
  currentVersionId: string | null;
  versionNumber: number;
  versionLabel: string;
  versionStatus: VersionStatus;
  title: string;
  contentMarkdown: string;
  contentHash: string;
  fileStorageKey: string | null;
  docType: DocType;
  status: DocumentStatus;
  securityLevel: SecurityLevel;
  aiIndexable: boolean;
  indexStatus: IndexStatus;
  effectiveDate: string | null;
  expiryDate: string | null;
  reviewCycleDays: number;
  verifiedAt: string | null;
  nextReviewAt: string | null;
  lockVersion: number;
  tags: string[];
  piiFlags: PiiFlag[];
  aclEntries: DocumentAclEntry[];
  updatedAt: string;
}

export interface DocumentVersionItem {
  id: string;
  documentId: string;
  versionNumber: number;
  versionLabel: string;
  versionStatus: VersionStatus;
  contentMarkdown: string;
  contentHash: string;
  fileStorageKey: string | null;
  changeNote: string | null;
  piiFlags: PiiFlag[];
  createdBy: string;
  createdAt: string;
}

export interface CreateDocumentPayload {
  departmentId: string;
  title: string;
  docType: DocType;
  securityLevel: SecurityLevel;
  aiIndexable: boolean;
  contentMarkdown: string;
  tags?: string[];
  effectiveDate?: string | null;
  expiryDate?: string | null;
  reviewCycleDays?: number;
  publish?: boolean;
}

export interface UpdateDocumentPayload {
  title: string;
  docType: DocType;
  securityLevel: SecurityLevel;
  aiIndexable: boolean;
  contentMarkdown: string;
  lockVersion: number;
  tags?: string[];
  effectiveDate?: string | null;
  expiryDate?: string | null;
  reviewCycleDays?: number;
}

export interface PublishNewVersionPayload {
  contentMarkdown: string;
  lockVersion: number;
  changeNote?: string;
  publish: boolean;
}

export interface FlagDocumentPayload {
  flagType: FlagType;
  reason: string;
}

export interface FlagDocumentResponse {
  documentId: string;
  status: DocumentStatus;
  flagType: FlagType;
  message: string;
}

export interface RetryIndexResponse {
  documentId: string;
  versionId: string;
  indexStatus: IndexStatus;
  indexedChunks: number;
  message: string;
}

export interface AiSuggestedMetadata {
  suggestedTitle: string;
  suggestedDocType: DocType;
  suggestedSecurityLevel: SecurityLevel;
  suggestedTags: string[];
  suggestedSummary: string;
  fallbackUsed: boolean;
}

export interface MatchedDocumentInfo {
  documentId: string;
  title: string;
  currentVersionLabel: string;
  matchType: "EXACT_HASH" | "TITLE_SIMILARITY";
  similarityScore: number;
  documentUrl: string;
}

export interface IdpAnalyzeResponse {
  storageKey: string;
  originalFilename: string;
  fileType: string;
  mimeType: string;
  sizeBytes: number;
  sha256Hash: string;
  departmentId: string;
  pageCount: number;
  requiresOcr: boolean;
  sensitiveDeclared: boolean;
  extractedMarkdown: string;
  piiScan: PiiScanResult;
  suggestedMetadata: AiSuggestedMetadata;
  matchedDocument: MatchedDocumentInfo | null;
  availableActions: IdpCommitAction[];
}

export interface IdpCommitRequest {
  storageKey: string;
  action: IdpCommitAction;
  targetDocumentId?: string | null;
  expectedLockVersion?: number | null;
  departmentId: string;
  title: string;
  docType: DocType;
  securityLevel: SecurityLevel;
  aiIndexable: boolean;
  contentMarkdown: string;
  aiSummary?: string | null;
  tags?: string[];
  effectiveDate?: string | null;
  expiryDate?: string | null;
  reviewCycleDays?: number;
  changeNote?: string | null;
  publish: boolean;
}

export interface IdpCommitResponse {
  documentId: string;
  versionId: string;
  versionNumber: number;
  versionLabel: string;
  status: DocumentStatus;
  versionStatus: VersionStatus;
  indexStatus: IndexStatus;
  indexedChunks: number;
  aiIndexable: boolean;
  lockVersion: number;
  piiFlags: PiiFlag[];
  message: string;
}
