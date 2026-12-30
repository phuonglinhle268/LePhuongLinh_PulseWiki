/**
 * Tầng gọi API cho Tab Gói cước & Hạn mức (KAN-163).
 */

import { apiRequest } from "./client";
import type {
  BillingSubscription,
  BillingUsage,
  PlanItem,
  UpgradePlanRequest,
} from "../types/billing.types";

/** Lấy danh sách gói cước hệ thống (GET /api/v1/billing/plans). */
export function listPlansApi(): Promise<PlanItem[]> {
  return apiRequest<PlanItem[]>("/billing/plans", {
    method: "GET",
    requiresAuth: true,
  });
}

/** Lấy thông tin gói cước & hạn mức hiện tại của tổ chức (GET /api/v1/billing/subscription). */
export function getSubscriptionApi(): Promise<BillingSubscription> {
  return apiRequest<BillingSubscription>("/billing/subscription", {
    method: "GET",
    requiresAuth: true,
  });
}

/** Lấy mức sử dụng tài nguyên thực tế (GET /api/v1/billing/usage). */
export function getBillingUsageApi(): Promise<BillingUsage> {
  return apiRequest<BillingUsage>("/billing/usage", {
    method: "GET",
    requiresAuth: true,
  });
}

/** Chuyển hoặc nâng cấp gói cước cho tổ chức (POST /api/v1/billing/upgrade). */
export function upgradePlanApi(
  payload: UpgradePlanRequest
): Promise<BillingSubscription> {
  return apiRequest<BillingSubscription>("/billing/upgrade", {
    method: "POST",
    body: payload,
    requiresAuth: true,
  });
}
