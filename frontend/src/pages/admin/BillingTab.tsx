/**
 * Tab Gói cước & Hạn mức dịch vụ nối API thật (KAN-163).
 *
 * Hiển thị:
 * - Gói cước hiện tại, trạng thái thuê bao & ngày kết thúc chu kỳ.
 * - 5 thanh tiến độ mức sử dụng thực tế (Thành viên, Phòng ban, Tài liệu, Dung lượng, Lượt AI).
 * - Bảng 3 gói cước (FREE / PRO / BUSINESS) theo chu kỳ Tháng/Năm và thao tác chuyển/nâng gói.
 */

import { useEffect, useState } from "react";
import {
  Check,
  CheckCircle2,
  CreditCard,
  Database,
  FileText,
  FolderKanban,
  Loader2,
  Sparkles,
  Users,
} from "lucide-react";
import {
  getBillingUsageApi,
  getSubscriptionApi,
  listPlansApi,
  upgradePlanApi,
} from "../../api/billing.api";
import type {
  BillingCycle,
  BillingSubscription,
  BillingUsage,
  PlanItem,
  SubscriptionStatus,
} from "../../types/billing.types";
import { formatDateVn, formatVnd } from "../../utils/format";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";
import { StatusBadge } from "../../components/common/StatusBadge";
import { ToastPortal } from "../../components/common/ToastPortal";

const UNLIMITED_THRESHOLD = 999999;

const SUBSCRIPTION_STATUS_META: Record<
  SubscriptionStatus,
  { label: string; variant: "success" | "warning" | "danger" | "neutral" }
> = {
  ACTIVE: { label: "Đang hoạt động", variant: "success" },
  GRACE_PERIOD: { label: "Gia hạn ân hạn", variant: "warning" },
  EXPIRED: { label: "Hết hạn", variant: "danger" },
  CANCELLED: { label: "Đã hủy", variant: "neutral" },
};

function formatQuotaNumber(value: number, unit = ""): string {
  if (value >= UNLIMITED_THRESHOLD) {
    return "Không giới hạn";
  }
  return `${value.toLocaleString("vi-VN")}${unit ? ` ${unit}` : ""}`;
}

function formatStorageUsage(usedMb: number, maxGb: number, maxMb: number): string {
  const usedLabel =
    usedMb >= 1024
      ? `${(usedMb / 1024).toFixed(2)} GB`
      : `${usedMb.toLocaleString("vi-VN")} MB`;
  if (maxGb >= UNLIMITED_THRESHOLD || maxMb >= UNLIMITED_THRESHOLD * 1024) {
    return `${usedLabel} / Không giới hạn`;
  }
  return `${usedLabel} / ${maxGb.toLocaleString("vi-VN")} GB`;
}

function calcPercent(used: number, max: number): number {
  if (max <= 0 || max >= UNLIMITED_THRESHOLD) {
    return 0;
  }
  return Math.min(100, Math.round((used / max) * 100));
}

function getBarColorClass(percent: number): string {
  if (percent >= 90) return "bg-rose-500";
  if (percent >= 75) return "bg-amber-500";
  return "bg-ai";
}

/** Tab Gói cước & Hạn mức dịch vụ (nối thật /api/v1/billing/*). */
export function BillingTab() {
  const [plans, setPlans] = useState<PlanItem[]>([]);
  const [subscription, setSubscription] = useState<BillingSubscription | null>(null);
  const [usage, setUsage] = useState<BillingUsage | null>(null);
  const [billingCycle, setBillingCycle] = useState<BillingCycle>("MONTHLY");

  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [upgradingPlanCode, setUpgradingPlanCode] = useState<string | null>(null);
  const [upgradeError, setUpgradeError] = useState<unknown>(null);
  const [toastMsg, setToastMsg] = useState<string | null>(null);

  async function loadBillingData() {
    setLoading(true);
    setLoadError(null);
    try {
      const [plansRes, subRes, usageRes] = await Promise.all([
        listPlansApi(),
        getSubscriptionApi(),
        getBillingUsageApi(),
      ]);
      setPlans(plansRes);
      setSubscription(subRes);
      setUsage(usageRes);
      setBillingCycle(subRes.billingCycle);
    } catch (err) {
      setLoadError(err);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadBillingData();
  }, []);

  useEffect(() => {
    if (!toastMsg) return;
    const timer = window.setTimeout(() => setToastMsg(null), 4000);
    return () => window.clearTimeout(timer);
  }, [toastMsg]);

  async function handleSelectPlan(plan: PlanItem) {
    if (!subscription) return;
    setUpgradeError(null);
    setUpgradingPlanCode(plan.code);
    try {
      const updatedSub = await upgradePlanApi({
        planCode: plan.code,
        billingCycle,
        extraSeats: subscription.extraSeats,
        extraStorageGb: subscription.extraStorageGb,
        extraAiQuota: subscription.extraAiQuota,
      });
      const updatedUsage = await getBillingUsageApi();
      setSubscription(updatedSub);
      setUsage(updatedUsage);
      setToastMsg(
        `Đã chuyển sang gói ${updatedSub.planName} (${
          updatedSub.billingCycle === "YEARLY" ? "Theo năm" : "Theo tháng"
        }).`
      );
    } catch (err) {
      setUpgradeError(err);
    } finally {
      setUpgradingPlanCode(null);
    }
  }

  if (loading) {
    return <LoadingState message="Đang tải thông tin gói cước và mức sử dụng..." />;
  }

  if (loadError || !subscription || !usage) {
    return (
      <div className="space-y-4">
        <ErrorBanner
          error={loadError}
          title="Không thể tải dữ liệu gói cước & hạn mức"
        />
        <button
          type="button"
          onClick={() => void loadBillingData()}
          className="px-4 py-2 rounded-xl bg-brand text-white text-sm font-medium hover:bg-brand-hover transition-colors"
        >
          Thử lại
        </button>
      </div>
    );
  }

  const statusMeta = SUBSCRIPTION_STATUS_META[subscription.status];

  const usageMeters = [
    {
      key: "members",
      label: "Thành viên",
      icon: Users,
      valueText: `${usage.membersUsed.toLocaleString("vi-VN")} / ${formatQuotaNumber(usage.maxMembers)}`,
      percent: calcPercent(usage.membersUsed, usage.maxMembers),
      unlimited: usage.maxMembers >= UNLIMITED_THRESHOLD,
    },
    {
      key: "departments",
      label: "Phòng ban",
      icon: FolderKanban,
      valueText: `${usage.departmentsUsed.toLocaleString("vi-VN")} / ${formatQuotaNumber(usage.maxDepartments)}`,
      percent: calcPercent(usage.departmentsUsed, usage.maxDepartments),
      unlimited: usage.maxDepartments >= UNLIMITED_THRESHOLD,
    },
    {
      key: "documents",
      label: "Tài liệu hoạt động",
      icon: FileText,
      valueText: `${usage.documentsUsed.toLocaleString("vi-VN")} / ${formatQuotaNumber(usage.maxDocuments)}`,
      percent: calcPercent(usage.documentsUsed, usage.maxDocuments),
      unlimited: usage.maxDocuments >= UNLIMITED_THRESHOLD,
    },
    {
      key: "storage",
      label: "Dung lượng lưu trữ",
      icon: Database,
      valueText: formatStorageUsage(
        usage.storageUsedMb,
        usage.maxStorageGb,
        usage.maxStorageMb
      ),
      percent:
        usage.maxStorageMb > 0 && usage.maxStorageGb < UNLIMITED_THRESHOLD
          ? Math.min(100, Math.round((usage.storageUsedMb / usage.maxStorageMb) * 100))
          : 0,
      unlimited: usage.maxStorageGb >= UNLIMITED_THRESHOLD,
    },
    {
      key: "ai",
      label: "Lượt hỏi đáp AI tháng này",
      icon: Sparkles,
      valueText: `${usage.aiUsedCount.toLocaleString("vi-VN")} / ${formatQuotaNumber(usage.monthlyAiQuota)}`,
      percent: calcPercent(usage.aiUsedCount, usage.monthlyAiQuota),
      unlimited: usage.monthlyAiQuota >= UNLIMITED_THRESHOLD,
    },
  ];

  return (
    <div className="space-y-6">
      {toastMsg && (
        <ToastPortal>
          <div
            role="status"
            className="pointer-events-auto flex items-center gap-2.5 px-4 py-3 rounded-xl bg-emerald-50 border border-emerald-200 text-emerald-900 shadow-lg text-sm font-medium"
          >
            <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
            <span>{toastMsg}</span>
          </div>
        </ToastPortal>
      )}

      {upgradeError != null && (
        <ErrorBanner
          error={upgradeError}
          title="Không thể cập nhật gói cước"
        />
      )}

      {/* Tóm tắt thuê bao hiện tại & 5 thanh mức sử dụng thực tế */}
      <section className="rounded-2xl bg-canvas border border-line p-6 shadow-[0_2px_12px_-4px_rgba(28,25,23,0.06)] space-y-5">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-4 border-b border-line">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-brand-soft text-brand flex items-center justify-center shrink-0">
              <CreditCard className="w-5 h-5" />
            </div>
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <h2 className="text-base font-bold text-ink">
                  Gói hiện tại: {subscription.planName}
                </h2>
                <StatusBadge variant={statusMeta.variant}>
                  {statusMeta.label}
                </StatusBadge>
              </div>
              <p className="text-xs text-ink-muted mt-0.5">
                Chu kỳ:{" "}
                <strong className="text-ink">
                  {subscription.billingCycle === "YEARLY" ? "Theo năm" : "Theo tháng"}
                </strong>{" "}
                · Gia hạn tiếp theo: {formatDateVn(subscription.currentPeriodEnd)}
              </p>
            </div>
          </div>

          <StatusBadge variant="neutral">{subscription.planCode}</StatusBadge>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {usageMeters.map((meter) => {
            const Icon = meter.icon;
            return (
              <div
                key={meter.key}
                className="p-3.5 rounded-xl bg-sidebar/70 border border-line/80 space-y-2"
              >
                <div className="flex items-center justify-between gap-2 text-xs">
                  <span className="inline-flex items-center gap-1.5 font-medium text-ink">
                    <Icon className="w-3.5 h-3.5 text-ink-muted shrink-0" />
                    {meter.label}
                  </span>
                  {!meter.unlimited && (
                    <span className="font-mono text-[11px] text-ink-muted">
                      {meter.percent}%
                    </span>
                  )}
                </div>

                <div className="text-xs font-semibold text-ink">
                  {meter.valueText}
                </div>

                <div className="h-2 w-full rounded-full bg-canvas border border-line/70 overflow-hidden">
                  <div
                    className={`h-full rounded-full transition-all duration-300 ${
                      meter.unlimited ? "bg-ai/40 w-full" : getBarColorClass(meter.percent)
                    }`}
                    style={meter.unlimited ? undefined : { width: `${meter.percent}%` }}
                  />
                </div>
              </div>
            );
          })}
        </div>
      </section>

      {/* Tiêu đề bảng gói & chuyển chu kỳ Tháng / Năm */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h3 className="text-base font-semibold text-ink">
            Chọn hoặc nâng cấp gói dịch vụ
          </h3>
          <p className="text-xs text-ink-muted mt-0.5">
            Thay đổi có hiệu lực ngay lập tức đối với hạn mức tài nguyên của công ty.
          </p>
        </div>

        <div className="inline-flex items-center p-1 rounded-xl bg-sidebar border border-line self-start sm:self-auto">
          <button
            type="button"
            onClick={() => setBillingCycle("MONTHLY")}
            className={`px-3.5 py-1.5 rounded-lg text-xs font-medium transition-all ${
              billingCycle === "MONTHLY"
                ? "bg-canvas text-ink shadow-sm"
                : "text-ink-muted hover:text-ink"
            }`}
          >
            Thanh toán theo tháng
          </button>
          <button
            type="button"
            onClick={() => setBillingCycle("YEARLY")}
            className={`px-3.5 py-1.5 rounded-lg text-xs font-medium transition-all flex items-center gap-1.5 ${
              billingCycle === "YEARLY"
                ? "bg-canvas text-ink shadow-sm"
                : "text-ink-muted hover:text-ink"
            }`}
          >
            <span>Theo năm</span>
            <span className="px-1.5 py-0.5 rounded bg-brand-soft text-brand text-[10px] font-semibold">
              Tiết kiệm
            </span>
          </button>
        </div>
      </div>

      {/* Bảng 3 gói cước thực từ API */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
        {plans.map((plan) => {
          const isCurrentPlan =
            subscription.planCode === plan.code &&
            subscription.billingCycle === billingCycle;
          const isSameCodeDifferentCycle =
            subscription.planCode === plan.code &&
            subscription.billingCycle !== billingCycle;
          const isRecommended = plan.code === "PRO";
          const displayMonthlyPrice =
            billingCycle === "MONTHLY"
              ? plan.monthlyPrice
              : Math.round(plan.yearlyPrice / 12);
          const isUpgradingThis = upgradingPlanCode === plan.code;

          return (
            <div
              key={plan.id}
              className={`relative rounded-[22px] border p-6 flex flex-col justify-between space-y-6 bg-white/95 transition-all duration-200 overflow-hidden ${
                isCurrentPlan
                  ? "border-ai ring-1 ring-ai/30 shadow-[0_14px_35px_-16px_rgba(43,122,120,0.22)]"
                  : isRecommended
                  ? "border-brand/70 ring-1 ring-brand/25 shadow-[0_18px_45px_-16px_rgba(200,90,63,0.18)]"
                  : "border-line/80 shadow-[0_10px_30px_-16px_rgba(28,25,23,0.08)]"
              }`}
            >
              {isRecommended && (
                <div
                  aria-hidden="true"
                  className="absolute inset-x-0 top-0 h-1 bg-gradient-to-r from-brand via-[#D47A5E] to-ai"
                />
              )}

              <div className="space-y-4">
                <div className="flex items-center justify-between gap-2">
                  <StatusBadge variant={isCurrentPlan ? "success" : isRecommended ? "brand" : "neutral"}>
                    {plan.code}
                  </StatusBadge>
                  {isCurrentPlan ? (
                    <span className="inline-flex items-center gap-1 text-xs font-semibold text-ai">
                      <CheckCircle2 className="w-3.5 h-3.5" />
                      Đang sử dụng
                    </span>
                  ) : isRecommended ? (
                    <span className="inline-flex items-center gap-1 text-xs font-semibold text-brand">
                      <Sparkles className="w-3.5 h-3.5" />
                      Khuyên dùng
                    </span>
                  ) : null}
                </div>

                <div>
                  <h4 className="text-base font-bold text-ink">{plan.name}</h4>
                </div>

                <div className="pt-3 border-t border-line">
                  <div className="flex items-baseline gap-1.5">
                    <span className="text-2xl font-bold text-ink">
                      {formatVnd(displayMonthlyPrice)}
                    </span>
                    {displayMonthlyPrice > 0 && (
                      <span className="text-xs text-ink-muted">/ tháng</span>
                    )}
                  </div>
                  {billingCycle === "YEARLY" && plan.yearlyPrice > 0 && (
                    <div className="text-[11px] text-ink-muted mt-0.5">
                      Thanh toán {formatVnd(plan.yearlyPrice)} / năm
                    </div>
                  )}
                  <div className="text-xs font-semibold text-ai mt-1.5">
                    {formatQuotaNumber(plan.maxStorageGb, "GB")} lưu trữ
                  </div>
                </div>

                <ul className="space-y-2 text-xs text-ink pt-1">
                  <li className="flex items-start gap-2">
                    <Check className="w-4 h-4 text-ai shrink-0 mt-0.5" />
                    <span>Thành viên: {formatQuotaNumber(plan.maxMembers)}</span>
                  </li>
                  <li className="flex items-start gap-2">
                    <Check className="w-4 h-4 text-ai shrink-0 mt-0.5" />
                    <span>Phòng ban: {formatQuotaNumber(plan.maxDepartments)}</span>
                  </li>
                  <li className="flex items-start gap-2">
                    <Check className="w-4 h-4 text-ai shrink-0 mt-0.5" />
                    <span>Tài liệu hoạt động: {formatQuotaNumber(plan.maxDocuments)}</span>
                  </li>
                  <li className="flex items-start gap-2">
                    <Check className="w-4 h-4 text-ai shrink-0 mt-0.5" />
                    <span>Lượt AI mỗi tháng: {formatQuotaNumber(plan.monthlyAiQuota)}</span>
                  </li>
                </ul>
              </div>

              <button
                type="button"
                disabled={isCurrentPlan || upgradingPlanCode !== null}
                onClick={() => void handleSelectPlan(plan)}
                className={`w-full py-2.5 px-4 rounded-xl text-sm font-semibold transition-all inline-flex items-center justify-center gap-2 ${
                  isCurrentPlan
                    ? "bg-sidebar border border-line text-ink-muted cursor-default"
                    : isRecommended
                    ? "btn-editorial-primary bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] hover:brightness-105 text-white shadow-md shadow-brand/20 disabled:opacity-50"
                    : "border border-line bg-sidebar hover:bg-surface-container text-ink disabled:opacity-50"
                }`}
              >
                {isUpgradingThis && <Loader2 className="w-4 h-4 animate-spin" />}
                <span>
                  {isCurrentPlan
                    ? "Gói đang sử dụng"
                    : isSameCodeDifferentCycle
                    ? `Chuyển sang chu kỳ ${billingCycle === "YEARLY" ? "Năm" : "Tháng"}`
                    : `Chọn gói ${plan.name}`}
                </span>
              </button>
            </div>
          );
        })}
      </div>
    </div>
  );
}
