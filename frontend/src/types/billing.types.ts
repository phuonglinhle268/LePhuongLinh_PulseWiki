/**
 * Kiểu dữ liệu cho Tab Gói cước & Hạn mức (Billing) khớp với Backend BillingController (KAN-163).
 */

export type BillingCycle = "MONTHLY" | "YEARLY";

export type SubscriptionStatus =
  | "ACTIVE"
  | "GRACE_PERIOD"
  | "EXPIRED"
  | "CANCELLED";

/** Thông tin 1 gói cước trả về từ GET /api/v1/billing/plans. */
export interface PlanItem {
  id: string;
  code: string;
  name: string;
  monthlyPrice: number;
  yearlyPrice: number;
  maxMembers: number;
  maxDepartments: number;
  maxDocuments: number;
  maxStorageGb: number;
  monthlyAiQuota: number;
}

/** Thông tin thuê bao hiện tại trả về từ GET /api/v1/billing/subscription. */
export interface BillingSubscription {
  planCode: string;
  planName: string;
  billingCycle: BillingCycle;
  status: SubscriptionStatus;
  extraSeats: number;
  extraStorageGb: number;
  extraAiQuota: number;
  maxMembers: number;
  maxDepartments: number;
  maxDocuments: number;
  maxStorageGb: number;
  monthlyAiQuota: number;
  currentPeriodEnd: string;
}

/** Mức sử dụng thực tế so với trần gói cước trả về từ GET /api/v1/billing/usage. */
export interface BillingUsage {
  planCode: string;
  membersUsed: number;
  maxMembers: number;
  departmentsUsed: number;
  maxDepartments: number;
  documentsUsed: number;
  maxDocuments: number;
  storageUsedMb: number;
  maxStorageGb: number;
  maxStorageMb: number;
  aiUsedCount: number;
  monthlyAiQuota: number;
}

/** Payload gửi lên POST /api/v1/billing/upgrade. */
export interface UpgradePlanRequest {
  planCode: string;
  billingCycle: BillingCycle;
  extraSeats: number;
  extraStorageGb: number;
  extraAiQuota: number;
}
