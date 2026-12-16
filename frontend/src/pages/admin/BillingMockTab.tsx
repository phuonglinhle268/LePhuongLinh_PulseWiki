/**
 * Tab Gói cước & Hạn mức dịch vụ cho tổ chức.
 *
 * Hiển thị 3 gói dịch vụ minh bạch theo dung lượng lưu trữ & quy mô đội ngũ:
 * - Miễn phí (10 GB)
 * - Chuyên nghiệp (500 GB)
 * - Doanh nghiệp (2 TB)
 */

import { useState } from "react";
import { Check, Info, Sparkles } from "lucide-react";
import { formatVnd } from "../../utils/format";
import { StatusBadge } from "../../components/common/StatusBadge";

interface PlanDefinition {
  code: "FREE" | "PRO" | "BUSINESS";
  name: string;
  tagline: string;
  monthlyPrice: number;
  yearlyPricePerMonth: number;
  storageLabel: string;
  recommended?: boolean;
  features: string[];
}

const FREEMIUM_PLANS: PlanDefinition[] = [
  {
    code: "FREE",
    name: "Gói Miễn phí",
    tagline: "Khởi động nhanh cho cá nhân và nhóm nhỏ trải nghiệm kho tri thức AI.",
    monthlyPrice: 0,
    yearlyPricePerMonth: 0,
    storageLabel: "10 GB lưu trữ",
    features: [
      "Tối đa 5 thành viên & 3 phòng ban cố định",
      "Tối đa 50 tài liệu đang hoạt động",
      "50 lượt hỏi đáp AI mỗi tháng",
      "Bảo vệ dữ liệu cá nhân (PII) & Nhật ký Kiểm toán cơ bản",
    ],
  },
  {
    code: "PRO",
    name: "Gói Chuyên nghiệp",
    tagline: "Phù hợp doanh nghiệp vận hành kho quy trình & tải tài liệu thông minh hằng ngày.",
    monthlyPrice: 590000,
    yearlyPricePerMonth: 472000,
    storageLabel: "500 GB lưu trữ",
    recommended: true,
    features: [
      "Tối đa 30 thành viên & 15 phòng ban cố định",
      "Tối đa 1.000 tài liệu đang hoạt động",
      "1.000 lượt hỏi đáp AI & nhận dạng tài liệu ảnh scan mỗi tháng",
      "Tự động phân luồng duyệt, bảng điểm chất lượng & báo cáo sức khỏe tri thức",
    ],
  },
  {
    code: "BUSINESS",
    name: "Gói Doanh nghiệp",
    tagline: "Toàn bộ năng lực quản trị tuân thủ, dung lượng lớn và mở rộng không giới hạn.",
    monthlyPrice: 1990000,
    yearlyPricePerMonth: 1592000,
    storageLabel: "2 TB lưu trữ",
    features: [
      "Không giới hạn thành viên, phòng ban & tài liệu",
      "5.000 lượt hỏi đáp AI ưu tiên mỗi tháng",
      "Lưu trữ Nhật ký Kiểm toán dài hạn & giới hạn tên miền email công ty",
      "Hỗ trợ kỹ thuật ưu tiên & tùy chỉnh nâng cao cho trợ lý AI",
    ],
  },
];

/** Tab Gói cước & Hạn mức dịch vụ. */
export function BillingMockTab() {
  const [billingCycle, setBillingCycle] = useState<"MONTHLY" | "YEARLY">("MONTHLY");
  const [selectedNotice, setSelectedNotice] = useState<string | null>(null);

  return (
    <div className="space-y-6">
      {/* Banner thông tin gói */}
      <div className="rounded-2xl border border-ai/25 bg-ai-soft/70 px-4 py-3.5 text-xs text-ink flex items-start gap-2.5">
        <Info className="w-4 h-4 text-ai shrink-0 mt-0.5" />
        <div className="space-y-0.5 leading-relaxed">
          <div className="font-semibold text-ink">Thông tin gói dịch vụ tổ chức</div>
          <p className="text-ink-muted">
            Mọi không gian làm việc mới đều được tặng sẵn gói <strong>Miễn phí (10 GB)</strong>.
            Tính năng nâng cấp gói và theo dõi dung lượng chi tiết theo thời gian thực sẽ sớm được
            kích hoạt.
          </p>
        </div>
      </div>

      {/* Tiêu đề & nút chuyển chu kỳ Tháng / Năm */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold text-ink">Gói cước &amp; Hạn mức</h2>
          <p className="text-xs text-ink-muted mt-0.5">
            Lựa chọn linh hoạt theo quy mô nhân sự và dung lượng lưu trữ tài liệu của công ty.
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
              -20%
            </span>
          </button>
        </div>
      </div>

      {selectedNotice && (
        <div className="animate-pop-in rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-900">
          {selectedNotice}
        </div>
      )}

      {/* 3 thẻ gói cước */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
        {FREEMIUM_PLANS.map((plan) => {
          const displayPrice =
            billingCycle === "MONTHLY" ? plan.monthlyPrice : plan.yearlyPricePerMonth;

          return (
            <div
              key={plan.code}
              className={`relative rounded-[22px] border p-6 flex flex-col justify-between space-y-6 bg-white/95 transition-all duration-200 hover:-translate-y-0.5 overflow-hidden ${
                plan.recommended
                  ? "border-brand/70 ring-1 ring-brand/25 shadow-[0_18px_45px_-16px_rgba(200,90,63,0.18)]"
                  : "border-line/80 shadow-[0_10px_30px_-16px_rgba(28,25,23,0.08)] hover:border-ink/20"
              }`}
            >
              {plan.recommended && (
                <div
                  aria-hidden="true"
                  className="absolute inset-x-0 top-0 h-1 bg-gradient-to-r from-brand via-[#D47A5E] to-ai"
                />
              )}
              <div className="space-y-4">
                <div className="flex items-center justify-between gap-2">
                  <StatusBadge variant={plan.recommended ? "brand" : "neutral"}>
                    {plan.code}
                  </StatusBadge>
                  {plan.recommended && (
                    <span className="inline-flex items-center gap-1 text-xs font-semibold text-brand">
                      <Sparkles className="w-3.5 h-3.5" />
                      Phổ biến nhất
                    </span>
                  )}
                </div>

                <div>
                  <h3 className="text-base font-bold text-ink">{plan.name}</h3>
                  <p className="text-xs text-ink-muted mt-1 leading-relaxed">{plan.tagline}</p>
                </div>

                <div className="pt-3 border-t border-line">
                  <div className="flex items-baseline gap-1.5">
                    <span className="text-2xl font-bold text-ink">
                      {formatVnd(displayPrice)}
                    </span>
                    {displayPrice > 0 && (
                      <span className="text-xs text-ink-muted">/ tháng</span>
                    )}
                  </div>
                  <div className="text-xs font-semibold text-ai mt-1">{plan.storageLabel}</div>
                </div>

                <ul className="space-y-2.5 text-xs text-ink pt-1">
                  {plan.features.map((feat) => (
                    <li key={feat} className="flex items-start gap-2">
                      <Check className="w-4 h-4 text-ai shrink-0 mt-0.5" />
                      <span className="leading-relaxed">{feat}</span>
                    </li>
                  ))}
                </ul>
              </div>

              <button
                type="button"
                onClick={() =>
                  setSelectedNotice(
                    `Đã ghi nhận nhu cầu sử dụng ${plan.name} (${
                      billingCycle === "MONTHLY" ? "thanh toán theo tháng" : "thanh toán theo năm"
                    }). Chức năng thanh toán & nâng cấp trực tuyến sẽ sớm được mở.`
                  )
                }
                className={`w-full py-2.5 px-4 rounded-xl text-sm font-semibold transition-all ${
                  plan.recommended
                    ? "btn-editorial-primary bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] hover:brightness-105 text-white shadow-md shadow-brand/20"
                    : "border border-line bg-sidebar hover:bg-surface-container text-ink"
                }`}
              >
                {plan.code === "FREE" ? "Gói khởi tạo mặc định" : `Chọn ${plan.name}`}
              </button>
            </div>
          );
        })}
      </div>
    </div>
  );
}
