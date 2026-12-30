/**
 * Trang Landing công khai (hiển thị tại / khi chưa đăng nhập).
 *
 * Thiết kế theo chuẩn UI/UX Pro Max & Fresh Warm Editorial:
 * - Hiệu ứng chuyển động tinh tế (Scroll Reveal, Stagger Grid, Card Hover Lift, Shimmer CTA,
 *   Floating Product Preview, Smooth FAQ Accordion) và tôn trọng prefers-reduced-motion.
 */

import { useState, type ReactNode } from "react";
import { Link } from "react-router-dom";
import {
  Activity,
  ArrowRight,
  BookOpen,
  Check,
  ChevronDown,
  FileSearch,
  Layers,
  Lock,
  MessageSquareText,
  Minus,
  ShieldCheck,
  Sparkles,
  Users,
  Zap,
} from "lucide-react";
import { PulseWikiLogo } from "../../components/auth/PulseWikiLogo";
import { RegisterWorkspaceForm } from "../../components/auth/RegisterWorkspaceForm";
import { StatusBadge } from "../../components/common/StatusBadge";
import { useScrollReveal } from "../../hooks/useScrollReveal";
import { formatVnd } from "../../utils/format";

interface LandingPlan {
  code: "FREE" | "PRO" | "BUSINESS";
  name: string;
  tagline: string;
  monthlyPrice: number;
  yearlyPricePerMonth: number;
  storageLabel: string;
  recommended?: boolean;
  highlights: string[];
}

const LANDING_PLANS: LandingPlan[] = [
  {
    code: "FREE",
    name: "Gói Miễn phí",
    tagline: "Khởi động nhanh cho cá nhân hoặc nhóm nhỏ trải nghiệm kho tri thức AI.",
    monthlyPrice: 0,
    yearlyPricePerMonth: 0,
    storageLabel: "10 GB lưu trữ",
    highlights: [
      "Tối đa 5 thành viên & 3 phòng ban cố định",
      "Tối đa 50 tài liệu đang hoạt động",
      "50 lượt hỏi đáp AI mỗi tháng",
      "Bảo vệ PII Pre-LLM & Nhật ký Kiểm toán cơ bản",
    ],
  },
  {
    code: "PRO",
    name: "Gói Chuyên nghiệp",
    tagline: "Phù hợp doanh nghiệp vận hành quy trình, tải tài liệu thông minh và kiểm soát chất lượng.",
    monthlyPrice: 590000,
    yearlyPricePerMonth: 472000,
    storageLabel: "500 GB lưu trữ",
    recommended: true,
    highlights: [
      "Tối đa 30 thành viên & 15 phòng ban cố định",
      "Tối đa 1.000 tài liệu đang hoạt động",
      "1.000 lượt hỏi đáp AI & OCR tài liệu scan mỗi tháng",
      "Auto-Triage chấm điểm, Diff Proposal & Health Dashboard",
    ],
  },
  {
    code: "BUSINESS",
    name: "Gói Doanh nghiệp",
    tagline: "Không giới hạn quy mô lưu trữ, kiểm toán dài hạn và phân quyền bảo mật cao.",
    monthlyPrice: 1990000,
    yearlyPricePerMonth: 1592000,
    storageLabel: "2 TB lưu trữ",
    highlights: [
      "Không giới hạn thành viên, phòng ban & tài liệu",
      "5.000 lượt hỏi đáp AI ưu tiên mỗi tháng",
      "Lưu trữ Audit Log dài hạn & xuất CSV an toàn",
      "Phân quyền ACL chi tiết & hỗ trợ kỹ thuật ưu tiên",
    ],
  },
];

interface ComparisonRow {
  feature: string;
  free: string | boolean;
  pro: string | boolean;
  business: string | boolean;
}

const COMPARISON_ROWS: ComparisonRow[] = [
  { feature: "Số lượng thành viên", free: "Tối đa 5", pro: "Tối đa 30", business: "Không giới hạn" },
  { feature: "Phòng ban cố định", free: "Tối đa 3", pro: "Tối đa 15", business: "Không giới hạn" },
  { feature: "Tài liệu đang hoạt động", free: "Tối đa 50", pro: "Tối đa 1.000", business: "Không giới hạn" },
  { feature: "Dung lượng lưu trữ", free: "10 GB", pro: "500 GB", business: "2 TB" },
  { feature: "Lượt hỏi đáp AI / tháng", free: "50 lượt", pro: "1.000 lượt", business: "5.000 lượt" },
  { feature: "Lưu trữ lịch sử phiên bản (v1.0 → v2.0)", free: true, pro: true, business: true },
  { feature: "Bảo vệ dữ liệu cá nhân Pre-LLM (PII)", free: true, pro: true, business: true },
  { feature: "Nhật ký Kiểm toán bất biến (Audit Log)", free: true, pro: true, business: true },
  { feature: "Smart Upload IDP & phát hiện tài liệu cũ", free: false, pro: true, business: true },
  { feature: "Auto-Triage 5 tiêu chí & Health Dashboard", free: false, pro: true, business: true },
  { feature: "Chia sẻ quyền chi tiết (document_acl)", free: false, pro: true, business: true },
];

interface FaqItem {
  question: string;
  answer: string;
}

const FAQ_ITEMS: FaqItem[] = [
  {
    question: "Dữ liệu của công ty tôi có bị lộ sang công ty khác hoặc dùng để huấn luyện AI không?",
    answer:
      "Không. Mọi truy vấn dữ liệu và tìm kiếm AI (Hybrid RAG) đều lọc nghiêm ngặt theo mã tổ chức (org_id) và quyền truy cập của người dùng ngay trong câu lệnh SQL trước khi đưa vào mô hình AI. Dữ liệu nội bộ không bao giờ dùng để huấn luyện mô hình công cộng.",
  },
  {
    question: "Nếu tài liệu có thông tin nhạy cảm (CCCD, số điện thoại, bảng lương) thì sao?",
    answer:
      "Hệ thống tích hợp bộ quét PII cục bộ (PiiScannerService) chạy trước khi gọi AI API. Tùy theo chính sách công ty (BLOCK, MASK_BEFORE_AI hoặc RESTRICTED_NO_AI), thông tin nhạy cảm sẽ bị chặn hoặc che mờ trước khi gửi ra ngoài và không bao giờ ghi raw PII vào nhật ký hệ thống.",
  },
  {
    question: "Khi đăng ký ngay trên trang này, tôi sẽ dùng gói nào?",
    answer:
      "Bạn sẽ được khởi tạo ngay một Không gian làm việc với gói Miễn phí (10 GB lưu trữ, tối đa 5 thành viên và 50 lượt AI mỗi tháng) mà không cần thẻ tín dụng. Sau khi đăng nhập, quản trị viên công ty có thể nâng cấp lên gói Chuyên nghiệp hoặc Doanh nghiệp bất cứ lúc nào trong mục Quản trị công ty.",
  },
  {
    question: "Tải lên file Word/PDF trùng với quy trình cũ thì hệ thống xử lý thế nào?",
    answer:
      "Tính năng Smart Upload IDP tự động trích xuất nội dung, đối chiếu với tài liệu hiện hành và cảnh báo nếu phát hiện tài liệu cũ tương đồng. Bạn có thể chọn Tạo phiên bản mới (giữ nguyên bản cũ ở trạng thái SUPERSEDED để tra cứu lịch sử) hoặc Tạo tài liệu độc lập.",
  },
  {
    question: "Nếu gói trả phí hết hạn, tài liệu và tài khoản của công ty có bị xóa không?",
    answer:
      "Không. Hệ thống áp dụng cơ chế ân hạn 7 ngày (Grace Period) và tự chuyển về chế độ giới hạn mềm (Soft-Limit) khi quá hạn: toàn bộ tài liệu và nhân sự hiện có vẫn được giữ nguyên và đọc bình thường, chỉ tạm khóa tạo mới hoặc mời thêm thành viên vượt trần cho tới khi gia hạn lại.",
  },
];

const HIGHLIGHT_FEATURES = [
  {
    icon: BookOpen,
    accent: "bg-brand-soft text-brand",
    title: "Kho Wiki & Phiên bản Bất biến",
    description:
      "Soạn thảo Markdown trực quan, lưu giữ toàn bộ lịch sử phiên bản (v1.0 SUPERSEDED → v2.0 CURRENT) mà không bao giờ ghi đè mất dấu vết.",
  },
  {
    icon: FileSearch,
    accent: "bg-ai-soft text-ai",
    title: "Smart Upload IDP & Nhận dạng Trùng lặp",
    description:
      "Tải lên PDF/DOCX/ảnh scan, tự động gợi ý tiêu đề, thẻ và phát hiện tài liệu cũ tương đồng để chọn nâng cấp phiên bản hoặc tạo mới.",
  },
  {
    icon: MessageSquareText,
    accent: "bg-brand-soft text-brand",
    title: "Hỏi đáp AI Hybrid RAG Có Trích dẫn",
    description:
      "Kết hợp tìm kiếm từ khóa + vector ngữ nghĩa, lọc quyền ngay từ SQL và trả lời kèm trích dẫn nguồn [1]..[n] bấm mở thẳng tới đoạn gốc.",
  },
  {
    icon: Lock,
    accent: "bg-ai-soft text-ai",
    title: "Chắn PII Pre-LLM & Audit Log Bất biến",
    description:
      "Tự động phát hiện và che mờ CCCD, số điện thoại, thông tin lương trước khi gọi AI; mọi thao tác quan trọng được ghi vào nhật ký chỉ thêm mới.",
  },
  {
    icon: Activity,
    accent: "bg-brand-soft text-brand",
    title: "Auto-Triage & Sức khỏe Tri thức",
    description:
      "Chấm điểm chất lượng tài liệu theo 5 tiêu chí, phát hiện tài liệu lỗi thời (NEEDS_REVIEW), xung đột nội dung và quản lý đề xuất chỉnh sửa (Diff).",
  },
  {
    icon: Users,
    accent: "bg-ai-soft text-ai",
    title: "Đa Doanh nghiệp & Phân quyền Chi tiết",
    description:
      "Cô lập hoàn toàn dữ liệu từng công ty theo org_id, kết hợp 5 vai trò RBAC, cây phòng ban cố định và chia sẻ tài liệu hạn chế (ACL).",
  },
];

/** Khối bọc kích hoạt hiệu ứng Scroll Reveal mượt mà khi người dùng cuộn tới. */
function RevealBlock({
  children,
  className = "",
}: {
  children: ReactNode;
  className?: string;
}) {
  const { ref, visible } = useScrollReveal<HTMLDivElement>();
  return (
    <div
      ref={ref}
      className={`reveal-section ${visible ? "reveal-visible" : ""} ${className}`}
    >
      {children}
    </div>
  );
}

/** Đầu mục chuẩn với huy hiệu pill, tiêu đề, dải accent gradient và mô tả. */
function SectionHeading({
  eyebrow,
  title,
  subtitle,
  centered = true,
  accentTone = "brand",
}: {
  eyebrow: string;
  title: string;
  subtitle?: string;
  centered?: boolean;
  accentTone?: "brand" | "ai";
}) {
  return (
    <div className={`space-y-3 ${centered ? "text-center max-w-2xl mx-auto" : "max-w-xl"}`}>
      <div
        className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-[11px] font-semibold uppercase tracking-[0.12em] ${
          accentTone === "ai"
            ? "bg-ai-soft text-ai border border-ai/20"
            : "bg-brand-soft text-brand border border-brand/20"
        }`}
      >
        <span
          className={`w-1.5 h-1.5 rounded-full ${
            accentTone === "ai" ? "bg-ai" : "bg-brand"
          }`}
        />
        <span>{eyebrow}</span>
      </div>

      <h2 className="text-2xl sm:text-3xl font-bold text-ink tracking-tight leading-tight">
        {title}
      </h2>

      <div className={`heading-accent-bar ${centered ? "mx-auto" : ""}`} />

      {subtitle && (
        <p className="text-sm text-ink-muted leading-relaxed pt-0.5">{subtitle}</p>
      )}
    </div>
  );
}

/** Trang Landing công khai hiển thị khi người dùng chưa đăng nhập truy cập /. */
export function LandingPage() {
  const [billingCycle, setBillingCycle] = useState<"MONTHLY" | "YEARLY">("MONTHLY");
  const [selectedPlanCode, setSelectedPlanCode] = useState<LandingPlan["code"] | null>(null);
  const [openFaqIndex, setOpenFaqIndex] = useState<number | null>(0);

  const selectedPlan = LANDING_PLANS.find((p) => p.code === selectedPlanCode) ?? null;

  function renderCell(val: string | boolean) {
    if (typeof val === "boolean") {
      return val ? (
        <span className="inline-flex items-center justify-center w-6 h-6 rounded-full bg-ai-soft text-ai">
          <Check className="w-3.5 h-3.5" aria-label="Có hỗ trợ" />
        </span>
      ) : (
        <Minus className="w-4 h-4 text-ink-muted/40 mx-auto" aria-label="Không bao gồm" />
      );
    }
    return <span className="text-xs font-medium text-ink">{val}</span>;
  }

  return (
    <div className="min-h-screen flex flex-col bg-workspace-atmosphere text-ink overflow-x-hidden">
      {/* 1. Header điều hướng công khai */}
      <header className="sticky top-0 z-40 border-b border-line/80 bg-white/85 backdrop-blur-md">
        <div className="max-w-6xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
          <a href="#top" className="shrink-0 transition-opacity hover:opacity-85">
            <PulseWikiLogo size="sm" />
          </a>

          <nav className="hidden md:flex items-center gap-6 text-sm font-medium text-ink-muted">
            <a href="#features" className="hover:text-brand transition-colors">
              Tính năng
            </a>
            <a href="#pricing" className="hover:text-brand transition-colors">
              Bảng giá
            </a>
            <a href="#compare" className="hover:text-brand transition-colors">
              So sánh gói
            </a>
            <a href="#faq" className="hover:text-brand transition-colors">
              Hỏi đáp
            </a>
            <a href="#register-free" className="hover:text-brand transition-colors">
              Đăng ký miễn phí
            </a>
          </nav>

          <div className="flex items-center gap-2.5 shrink-0">
            <Link
              to="/login"
              className="px-3.5 py-2 rounded-xl border border-line bg-canvas text-xs sm:text-sm font-medium text-ink hover:bg-sidebar hover:border-ink/25 transition-all"
            >
              Đăng nhập
            </Link>
            <a
              href="#register-free"
              className="btn-editorial-primary px-3.5 py-2 rounded-xl bg-gradient-to-r from-brand to-brand-hover text-white text-xs sm:text-sm font-semibold shadow-sm shadow-brand/20 hover:brightness-105 active:scale-[0.98] transition-all"
            >
              Dùng miễn phí
            </a>
          </div>
        </div>
      </header>

      <main id="top" className="flex-1">
        {/* 2. Hero Section + Ambient Orbs + Floating Product Preview */}
        <section className="relative overflow-hidden border-b border-line/70 bg-hero-editorial">
          <div aria-hidden="true" className="pointer-events-none absolute inset-0 bg-editorial-dots opacity-55" />
          <div
            aria-hidden="true"
            className="pointer-events-none absolute -top-24 -left-20 w-80 h-80 rounded-full bg-brand/15 blur-3xl animate-orb-drift"
          />
          <div
            aria-hidden="true"
            className="pointer-events-none absolute -bottom-24 -right-16 w-96 h-96 rounded-full bg-ai/15 blur-3xl animate-orb-drift"
          />

          <div className="relative max-w-6xl mx-auto px-4 sm:px-6 pt-14 pb-16 sm:pt-20 sm:pb-22">
            <div className="max-w-3xl mx-auto text-center space-y-6 stagger-grid stagger-immediate">
              <div className="inline-flex items-center gap-2 px-3.5 py-1.5 rounded-full bg-white/85 backdrop-blur-sm border border-brand/25 text-brand text-xs font-semibold shadow-sm">
                <Sparkles className="w-3.5 h-3.5" />
                <span>Multi-tenant Hybrid Wiki &amp; Light DMS tích hợp AI</span>
              </div>

              <h1 className="text-3xl sm:text-5xl font-bold tracking-tight text-ink leading-[1.14]">
                Biến tài liệu nội bộ thành{" "}
                <span className="bg-gradient-to-r from-brand via-[#B94E35] to-ai bg-clip-text text-transparent">
                  kho tri thức sống
                </span>{" "}
                có trích dẫn &amp; bảo mật tuyệt đối
              </h1>

              <p className="text-base sm:text-lg text-ink-muted leading-relaxed max-w-2xl mx-auto">
                PulseWiki AI giúp doanh nghiệp chuẩn hóa quy trình, tự động phát hiện tài liệu cũ khi tải lên,
                hỏi đáp AI trích dẫn chính xác từng đoạn và chặn rò rỉ dữ liệu nhạy cảm (PII) trước khi chạm tới LLM.
              </p>

              <div className="flex flex-wrap items-center justify-center gap-3 pt-1">
                <a
                  href="#register-free"
                  className="group btn-editorial-primary inline-flex items-center gap-2 px-6 py-3 rounded-xl bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] text-white text-sm font-semibold shadow-md shadow-brand/25 hover:brightness-105 active:scale-[0.98] transition-all"
                >
                  <span>Bắt đầu Miễn phí (10 GB)</span>
                  <ArrowRight className="w-4 h-4 transition-transform group-hover:translate-x-0.5" />
                </a>
                <Link
                  to="/login"
                  className="inline-flex items-center gap-2 px-6 py-3 rounded-xl border border-line bg-white/90 backdrop-blur-sm text-ink text-sm font-semibold hover:bg-canvas hover:border-ink/25 transition-all shadow-sm"
                >
                  <span>Đăng nhập Hệ thống</span>
                </Link>
              </div>

              <div className="flex flex-wrap items-center justify-center gap-x-6 gap-y-2 pt-2 text-xs text-ink-muted">
                <span className="inline-flex items-center gap-1.5">
                  <ShieldCheck className="w-4 h-4 text-ai" />
                  0% rò rỉ quyền &amp; tenant
                </span>
                <span className="inline-flex items-center gap-1.5">
                  <Check className="w-4 h-4 text-ai" />
                  Không cần thẻ tín dụng
                </span>
                <span className="inline-flex items-center gap-1.5">
                  <Zap className="w-4 h-4 text-brand" />
                  Khởi tạo Workspace trong 30 giây
                </span>
              </div>
            </div>

            {/* Khung mô phỏng sản phẩm nổi tạo chiều sâu trực quan */}
            <div className="mt-12 max-w-4xl mx-auto animate-fade-up">
              <div className="rounded-[24px] bg-white/90 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-[0_28px_70px_-20px_rgba(28,25,23,0.18)] overflow-hidden">
                <div className="px-4 py-2.5 bg-sidebar/90 border-b border-line flex items-center justify-between">
                  <div className="flex items-center gap-1.5">
                    <span className="w-2.5 h-2.5 rounded-full bg-rose-400/80" />
                    <span className="w-2.5 h-2.5 rounded-full bg-amber-400/80" />
                    <span className="w-2.5 h-2.5 rounded-full bg-emerald-400/80" />
                  </div>
                  <div className="text-[11px] font-mono text-ink-muted">
                    pulsewiki.ai · Hybrid RAG + Smart IDP
                  </div>
                  <span className="inline-flex items-center gap-1 text-[11px] font-medium text-ai">
                    <Lock className="w-3 h-3" />
                    PII Protected
                  </span>
                </div>

                <div className="p-5 sm:p-6 grid grid-cols-1 md:grid-cols-12 gap-4 items-stretch">
                  <div className="md:col-span-7 rounded-2xl bg-sidebar/60 border border-line/80 p-4 space-y-3">
                    <div className="flex items-center justify-between text-xs">
                      <span className="inline-flex items-center gap-1.5 font-semibold text-ai">
                        <MessageSquareText className="w-3.5 h-3.5" />
                        Trợ lý Tri thức AI
                      </span>
                      <StatusBadge variant="success">CURRENT v2.0</StatusBadge>
                    </div>
                    <div className="p-2.5 rounded-xl bg-canvas border border-line text-xs text-ink font-medium">
                      &ldquo;Quy trình nghỉ phép năm và thanh toán công tác phí áp dụng như thế nào?&rdquo;
                    </div>
                    <div className="p-3 rounded-xl bg-canvas border border-ai/25 text-xs text-ink-muted leading-relaxed space-y-2">
                      <p>
                        Nhân viên chính thức được hưởng 12 ngày phép/năm{" "}
                        <span className="inline-flex items-center px-1.5 py-0.5 rounded bg-ai-soft text-ai font-semibold text-[10px]">
                          [1]
                        </span>
                        . Đề nghị thanh toán công tác phí nộp trong 05 ngày làm việc sau chuyến đi{" "}
                        <span className="inline-flex items-center px-1.5 py-0.5 rounded bg-ai-soft text-ai font-semibold text-[10px]">
                          [2]
                        </span>
                        .
                      </p>
                      <div className="flex flex-wrap gap-1.5 pt-1">
                        <span className="px-2 py-0.5 rounded-md bg-sidebar border border-line text-[10px] font-medium text-ink">
                          [1] Chính sách Nhân sự 2026
                        </span>
                        <span className="px-2 py-0.5 rounded-md bg-sidebar border border-line text-[10px] font-medium text-ink">
                          [2] Quy chế Tài chính v2.0
                        </span>
                      </div>
                    </div>
                  </div>

                  <div className="md:col-span-5 rounded-2xl bg-sidebar/60 border border-line/80 p-4 flex flex-col justify-between space-y-3 animate-float-slow">
                    <div className="space-y-2.5">
                      <div className="flex items-center justify-between text-xs">
                        <span className="inline-flex items-center gap-1.5 font-semibold text-brand">
                          <Layers className="w-3.5 h-3.5" />
                          Smart Upload IDP
                        </span>
                        <StatusBadge variant="warning">Phát hiện bản cũ</StatusBadge>
                      </div>
                      <div className="p-2.5 rounded-xl bg-canvas border border-line text-[11px] space-y-1">
                        <div className="font-semibold text-ink">
                          Quy_trinh_Onboarding_2026.pdf
                        </div>
                        <div className="text-ink-muted">
                          Trùng khớp 87% với bản <span className="font-mono">v1.0</span>
                        </div>
                      </div>
                    </div>
                    <div className="grid grid-cols-2 gap-2 text-[11px]">
                      <div className="px-2.5 py-1.5 rounded-lg bg-brand text-white font-semibold text-center">
                        Lên bản v2.0
                      </div>
                      <div className="px-2.5 py-1.5 rounded-lg bg-canvas border border-line text-ink font-medium text-center">
                        Tạo mới
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* 3. Tính năng nổi bật */}
        <section id="features" className="max-w-6xl mx-auto px-4 sm:px-6 py-16 sm:py-20 space-y-12">
          <RevealBlock>
            <SectionHeading
              eyebrow="Tính năng cốt lõi"
              title="Thiết kế chuyên biệt cho vận hành tri thức doanh nghiệp"
              subtitle="Từ soạn thảo Wiki, quản lý vòng đời phiên bản đến hỏi đáp AI an toàn và kiểm toán tuân thủ."
            />
          </RevealBlock>

          <RevealBlock>
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5 stagger-grid">
              {HIGHLIGHT_FEATURES.map((feat) => {
                const Icon = feat.icon;
                return (
                  <div
                    key={feat.title}
                    className="group rounded-2xl bg-canvas border border-line/85 p-6 shadow-[0_4px_20px_-10px_rgba(28,25,23,0.08)] space-y-3 card-hover-lift hover:border-brand/35"
                  >
                    <div
                      className={`w-11 h-11 rounded-xl ${feat.accent} flex items-center justify-center transition-transform duration-200 group-hover:scale-110 group-hover:-rotate-3`}
                    >
                      <Icon className="w-5 h-5" />
                    </div>
                    <h3 className="text-base font-bold text-ink">{feat.title}</h3>
                    <p className="text-xs sm:text-sm text-ink-muted leading-relaxed">
                      {feat.description}
                    </p>
                  </div>
                );
              })}
            </div>
          </RevealBlock>
        </section>

        {/* 4. Bảng giá dịch vụ */}
        <section id="pricing" className="border-y border-line/80 bg-[#FAF8F5]/85">
          <div className="max-w-6xl mx-auto px-4 sm:px-6 py-16 sm:py-20 space-y-10">
            <RevealBlock>
              <div className="flex flex-col md:flex-row md:items-end justify-between gap-6">
                <SectionHeading
                  eyebrow="Bảng giá minh bạch"
                  title="Linh hoạt theo quy mô đội ngũ & dung lượng lưu trữ"
                  subtitle="Mọi tổ chức đều có thể bắt đầu bằng gói Miễn phí 10 GB và nâng cấp ngay trong ứng dụng khi cần."
                  centered={false}
                  accentTone="ai"
                />

                <div className="inline-flex items-center p-1 rounded-xl bg-canvas border border-line self-start shadow-sm">
                  <button
                    type="button"
                    onClick={() => setBillingCycle("MONTHLY")}
                    className={`px-3.5 py-1.5 rounded-lg text-xs font-medium transition-all ${
                      billingCycle === "MONTHLY"
                        ? "bg-brand text-white shadow-sm"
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
                        ? "bg-brand text-white shadow-sm"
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
            </RevealBlock>

            <RevealBlock>
              <div className="grid grid-cols-1 lg:grid-cols-3 gap-5 stagger-grid">
                {LANDING_PLANS.map((plan) => {
                  const displayPrice =
                    billingCycle === "MONTHLY" ? plan.monthlyPrice : plan.yearlyPricePerMonth;
                  const isSelected = selectedPlanCode === plan.code;

                  return (
                    <div
                      key={plan.code}
                      onClick={() => setSelectedPlanCode(plan.code)}
                      className={`relative rounded-[22px] border p-6 flex flex-col justify-between space-y-6 bg-canvas overflow-hidden card-hover-lift cursor-pointer ${
                        isSelected
                          ? "border-brand ring-2 ring-brand/40 shadow-[0_22px_50px_-16px_rgba(200,90,63,0.28)]"
                          : plan.recommended
                          ? "border-brand/70 ring-1 ring-brand/25 shadow-[0_18px_45px_-16px_rgba(200,90,63,0.18)]"
                          : "border-line shadow-[0_10px_30px_-16px_rgba(28,25,23,0.08)]"
                      }`}
                    >
                      {(plan.recommended || isSelected) && (
                        <div
                          aria-hidden="true"
                          className="absolute inset-x-0 top-0 h-1 bg-gradient-to-r from-brand via-[#D47A5E] to-ai"
                        />
                      )}

                      <div className="space-y-4">
                        <div className="flex items-center justify-between gap-2">
                          <StatusBadge variant={isSelected || plan.recommended ? "brand" : "neutral"}>
                            {plan.code}
                          </StatusBadge>
                          {isSelected ? (
                            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-brand text-white text-[11px] font-semibold shadow-sm animate-pop-in">
                              <Check className="w-3 h-3" />
                              Đã chọn
                            </span>
                          ) : plan.recommended ? (
                            <span className="inline-flex items-center gap-1 text-xs font-semibold text-brand">
                              <Sparkles className="w-3.5 h-3.5" />
                              Phổ biến nhất
                            </span>
                          ) : null}
                        </div>

                        <div>
                          <h3 className="text-lg font-bold text-ink">{plan.name}</h3>
                          <p className="text-xs text-ink-muted mt-1 leading-relaxed">
                            {plan.tagline}
                          </p>
                        </div>

                        <div className="pt-3 border-t border-line">
                          <div className="flex items-baseline gap-1.5">
                            <span className="text-2xl font-bold text-ink transition-all duration-200">
                              {formatVnd(displayPrice)}
                            </span>
                            {displayPrice > 0 && (
                              <span className="text-xs text-ink-muted">/ tháng</span>
                            )}
                          </div>
                          <div className="text-xs font-semibold text-ai mt-1">
                            {plan.storageLabel}
                          </div>
                        </div>

                        <ul className="space-y-2.5 text-xs text-ink pt-1">
                          {plan.highlights.map((item) => (
                            <li key={item} className="flex items-start gap-2">
                              <Check className="w-4 h-4 text-ai shrink-0 mt-0.5" />
                              <span className="leading-relaxed">{item}</span>
                            </li>
                          ))}
                        </ul>
                      </div>

                      <a
                        href="#register-free"
                        onClick={(e) => {
                          e.stopPropagation();
                          setSelectedPlanCode(plan.code);
                        }}
                        className={`w-full py-2.5 px-4 rounded-xl text-sm font-semibold text-center transition-all ${
                          isSelected
                            ? "btn-editorial-primary bg-brand text-white shadow-md shadow-brand/25"
                            : plan.recommended
                            ? "btn-editorial-primary bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] text-white shadow-md shadow-brand/20 hover:brightness-105"
                            : "border border-line bg-sidebar hover:bg-surface-container text-ink"
                        }`}
                      >
                        {isSelected
                          ? `Đã chọn ${plan.name} →`
                          : plan.code === "FREE"
                          ? "Đăng ký miễn phí ngay"
                          : "Bắt đầu miễn phí & nâng cấp sau"}
                      </a>
                    </div>
                  );
                })}
              </div>
            </RevealBlock>
          </div>
        </section>

        {/* 5. So sánh chi tiết các gói */}
        <section id="compare" className="max-w-6xl mx-auto px-4 sm:px-6 py-16 sm:py-20 space-y-10">
          <RevealBlock>
            <SectionHeading
              eyebrow="So sánh chi tiết"
              title="Đối chiếu hạn mức & tính năng giữa 3 gói"
            />
          </RevealBlock>

          <RevealBlock>
            <div className="overflow-x-auto rounded-2xl border border-line bg-canvas shadow-[0_8px_30px_-14px_rgba(28,25,23,0.1)]">
              <table className="w-full min-w-[640px] text-left border-collapse">
                <thead>
                  <tr className="border-b border-line bg-sidebar/80">
                    <th className="py-3.5 px-5 text-xs font-semibold uppercase tracking-wider text-ink-muted">
                      Tiêu chí / Tính năng
                    </th>
                    <th className="py-3.5 px-4 text-center text-xs font-bold text-ink">
                      Miễn phí (FREE)
                    </th>
                    <th className="py-3.5 px-4 text-center text-xs font-bold text-brand bg-brand-soft/45">
                      Chuyên nghiệp (PRO)
                    </th>
                    <th className="py-3.5 px-4 text-center text-xs font-bold text-ink">
                      Doanh nghiệp (BUSINESS)
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-line/80 text-sm">
                  {COMPARISON_ROWS.map((row) => (
                    <tr key={row.feature} className="hover:bg-sidebar/55 transition-colors">
                      <td className="py-3.5 px-5 text-xs sm:text-sm font-medium text-ink">
                        {row.feature}
                      </td>
                      <td className="py-3.5 px-4 text-center">{renderCell(row.free)}</td>
                      <td className="py-3.5 px-4 text-center bg-brand-soft/20">
                        {renderCell(row.pro)}
                      </td>
                      <td className="py-3.5 px-4 text-center">{renderCell(row.business)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </RevealBlock>
        </section>

        {/* 6. Hỏi đáp thường gặp (FAQ Smooth Dropdown) */}
        <section id="faq" className="border-y border-line/80 bg-[#FAF8F5]/85">
          <div className="max-w-4xl mx-auto px-4 sm:px-6 py-16 sm:py-20 space-y-10">
            <RevealBlock>
              <SectionHeading
                eyebrow="Hỏi đáp thường gặp"
                title="Giải đáp thắc mắc trước khi triển khai"
                accentTone="ai"
              />
            </RevealBlock>

            <RevealBlock>
              <div className="space-y-3">
                {FAQ_ITEMS.map((item, idx) => {
                  const isOpen = openFaqIndex === idx;
                  return (
                    <div
                      key={item.question}
                      className={`rounded-2xl border bg-canvas overflow-hidden transition-all duration-200 ${
                        isOpen
                          ? "border-brand/40 shadow-[0_10px_28px_-14px_rgba(200,90,63,0.18)]"
                          : "border-line shadow-sm hover:border-ink/20"
                      }`}
                    >
                      <button
                        type="button"
                        aria-expanded={isOpen}
                        onClick={() => setOpenFaqIndex(isOpen ? null : idx)}
                        className="w-full px-5 py-4 flex items-center justify-between gap-4 text-left hover:bg-sidebar/40 transition-colors"
                      >
                        <span className="text-sm sm:text-base font-semibold text-ink">
                          {item.question}
                        </span>
                        <ChevronDown
                          className={`w-4 h-4 text-ink-muted shrink-0 transition-transform duration-300 ${
                            isOpen ? "rotate-180 text-brand" : ""
                          }`}
                        />
                      </button>

                      {/* Hiệu ứng trượt mở mượt mà bằng CSS Grid */}
                      <div
                        className={`grid transition-[grid-template-rows,opacity] duration-300 ease-out ${
                          isOpen ? "grid-rows-[1fr] opacity-100" : "grid-rows-[0fr] opacity-0"
                        }`}
                      >
                        <div className="overflow-hidden">
                          <div className="px-5 pb-4 pt-2 text-xs sm:text-sm text-ink-muted leading-relaxed border-t border-line/60 bg-sidebar/25">
                            {item.answer}
                          </div>
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            </RevealBlock>
          </div>
        </section>

        {/* 7. Form Đăng ký Miễn phí ngay trên Landing Page (mặc định gói FREE) */}
        <section id="register-free" className="max-w-6xl mx-auto px-4 sm:px-6 py-16 sm:py-20">
          <RevealBlock>
            <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 lg:gap-10 items-start">
              <div className="lg:col-span-5 space-y-5 lg:pt-4">
                <StatusBadge variant="brand">Bắt đầu miễn phí · Gói FREE 10 GB</StatusBadge>
                <h2 className="text-2xl sm:text-3xl font-bold text-ink tracking-tight leading-tight">
                  Khởi tạo Không gian làm việc của bạn ngay hôm nay
                </h2>
                <div className="heading-accent-bar" />
                <p className="text-sm text-ink-muted leading-relaxed">
                  Tạo tài khoản quản trị và không gian công ty mặc định với gói{" "}
                  <strong className="text-ink">Miễn phí (10 GB)</strong>. Không cần thẻ tín dụng,
                  có thể nâng cấp lên PRO hoặc BUSINESS bất cứ lúc nào sau khi đăng nhập.
                </p>

                <ul className="space-y-2.5 text-sm text-ink">
                  <li className="flex items-center gap-2.5">
                    <Check className="w-4 h-4 text-ai shrink-0" />
                    <span>10 GB lưu trữ tài liệu &amp; lịch sử phiên bản</span>
                  </li>
                  <li className="flex items-center gap-2.5">
                    <Check className="w-4 h-4 text-ai shrink-0" />
                    <span>Tối đa 5 thành viên &amp; 3 phòng ban cố định</span>
                  </li>
                  <li className="flex items-center gap-2.5">
                    <Check className="w-4 h-4 text-ai shrink-0" />
                    <span>50 lượt hỏi đáp AI trích dẫn nguồn mỗi tháng</span>
                  </li>
                </ul>

                <div className="pt-2 text-sm text-ink-muted">
                  Đã có tài khoản trong hệ thống?{" "}
                  <Link
                    to="/login"
                    className="font-semibold text-brand hover:text-brand-hover hover:underline"
                  >
                    Đăng nhập tại đây →
                  </Link>
                </div>
              </div>

              <div className="lg:col-span-7 rounded-[24px] bg-canvas border border-line p-6 sm:p-8 shadow-[0_24px_60px_-20px_rgba(28,25,23,0.14)] relative overflow-hidden">
                <div
                  aria-hidden="true"
                  className="absolute inset-x-0 top-0 h-1 bg-gradient-to-r from-brand via-[#D47A5E] to-ai"
                />
                <div className="mb-5 pb-4 border-b border-line">
                  <h3 className="text-lg font-bold text-ink">
                    Đăng ký Workspace Miễn phí
                  </h3>
                  <p className="text-xs text-ink-muted mt-0.5">
                    Mặc định khởi tạo gói FREE 10 GB · Phòng ban đầu tiên &ldquo;Chung&rdquo;
                  </p>
                </div>

                {selectedPlan && (
                  <div className="mb-4 rounded-xl border border-brand/30 bg-brand-soft/60 px-3.5 py-2.5 text-xs text-ink flex items-start justify-between gap-3 animate-pop-in">
                    <div className="space-y-0.5">
                      <div className="font-semibold text-brand">
                        Bạn vừa chọn: {selectedPlan.name} ({selectedPlan.code} · {selectedPlan.storageLabel})
                      </div>
                      <p className="text-ink-muted">
                        {selectedPlan.code === "FREE"
                          ? "Tài khoản sẽ được khởi tạo ngay với gói Miễn phí 10 GB."
                          : "Workspace mới sẽ khởi tạo ở gói Miễn phí 10 GB trước; sau khi đăng nhập bạn có thể nâng cấp lên gói này trong Quản trị công ty."}
                      </p>
                    </div>
                    <button
                      type="button"
                      onClick={() => setSelectedPlanCode(null)}
                      className="text-[11px] font-medium text-ink-muted hover:text-ink shrink-0"
                    >
                      Bỏ chọn
                    </button>
                  </div>
                )}

                <RegisterWorkspaceForm
                  idPrefix="landing-reg"
                  submitLabel="Đăng ký & Vào Workspace Miễn phí"
                />
              </div>
            </div>
          </RevealBlock>
        </section>

        {/* 8. CTA Banner tối & Footer 4 cột (tham khảo mẫu giao diện SaaS tối) */}
        <section className="relative overflow-hidden bg-gradient-to-b from-[#0E1733] via-[#0B1228] to-[#080D1D] text-white border-t border-white/10">
          <div
            aria-hidden="true"
            className="pointer-events-none absolute top-0 left-1/4 w-96 h-96 rounded-full bg-brand/15 blur-3xl animate-orb-drift"
          />
          <div
            aria-hidden="true"
            className="pointer-events-none absolute bottom-12 right-1/4 w-80 h-80 rounded-full bg-ai/15 blur-3xl animate-orb-drift"
          />

          <RevealBlock>
            <div className="relative max-w-4xl mx-auto px-4 sm:px-6 py-16 sm:py-20 text-center space-y-6">
              <div className="inline-flex items-center gap-2 px-3.5 py-1.5 rounded-full bg-white/10 border border-white/15 text-xs font-medium text-sky-200">
                <Zap className="w-3.5 h-3.5 text-sky-300" />
                <span>Bắt đầu trong 30 giây · Hoàn toàn Miễn phí</span>
              </div>

              <h2 className="text-2xl sm:text-4xl font-bold tracking-tight text-white">
                Sẵn sàng chuẩn hóa kho tri thức doanh nghiệp?
              </h2>

              <p className="text-sm sm:text-base text-slate-300 max-w-2xl mx-auto leading-relaxed">
                Trải nghiệm ngay nền tảng Wiki nội bộ tích hợp AI có trích dẫn nguồn, phát hiện tài liệu cũ
                và bảo vệ PII đa doanh nghiệp. Không cần thẻ tín dụng để bắt đầu.
              </p>

              <div className="flex flex-wrap items-center justify-center gap-3 pt-2">
                <a
                  href="#register-free"
                  className="group btn-editorial-primary inline-flex items-center gap-2 px-6 py-3 rounded-xl bg-brand hover:bg-brand-hover text-white text-sm font-semibold shadow-lg shadow-brand/30 active:scale-[0.98] transition-all"
                >
                  <span>Đăng ký Miễn phí ngay</span>
                  <ArrowRight className="w-4 h-4 transition-transform group-hover:translate-x-0.5" />
                </a>
                <Link
                  to="/login"
                  className="inline-flex items-center gap-2 px-6 py-3 rounded-xl bg-white/5 hover:bg-white/10 border border-white/15 text-white text-sm font-semibold transition-colors"
                >
                  <span>Đăng nhập Hệ thống</span>
                </Link>
              </div>
            </div>
          </RevealBlock>

          <footer className="relative border-t border-white/10 bg-[#070B18]">
            <div className="max-w-6xl mx-auto px-4 sm:px-6 py-12 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-8">
              <div className="space-y-3">
                <div className="flex items-center gap-2.5">
                  <div className="w-8 h-8 rounded-lg bg-brand text-white flex items-center justify-center font-bold text-sm">
                    PW
                  </div>
                  <div>
                    <div className="text-sm font-bold tracking-wide text-white">
                      PULSEWIKI.AI
                    </div>
                    <div className="text-[11px] text-slate-400">
                      Intelligent Knowledge Platform
                    </div>
                  </div>
                </div>
                <p className="text-xs text-slate-400 leading-relaxed">
                  Nền tảng Hybrid Wiki &amp; Light DMS đa doanh nghiệp tích hợp Hybrid RAG,
                  Smart Upload IDP và bảo vệ dữ liệu nhạy cảm Pre-LLM.
                </p>
              </div>

              <div className="space-y-3">
                <div className="text-xs font-semibold uppercase tracking-wider text-slate-300">
                  Khám phá
                </div>
                <ul className="space-y-2 text-xs text-slate-400">
                  <li>
                    <a href="#features" className="hover:text-white transition-colors">
                      Tính năng nổi bật
                    </a>
                  </li>
                  <li>
                    <a href="#pricing" className="hover:text-white transition-colors">
                      Bảng giá dịch vụ
                    </a>
                  </li>
                  <li>
                    <a href="#compare" className="hover:text-white transition-colors">
                      So sánh chi tiết gói
                    </a>
                  </li>
                  <li>
                    <a href="#faq" className="hover:text-white transition-colors">
                      Hỏi đáp thường gặp
                    </a>
                  </li>
                </ul>
              </div>

              <div className="space-y-3">
                <div className="text-xs font-semibold uppercase tracking-wider text-slate-300">
                  Gói dịch vụ
                </div>
                <ul className="space-y-2 text-xs text-slate-400">
                  <li>
                    <a href="#pricing" className="hover:text-white transition-colors">
                      Gói Miễn phí (10 GB)
                    </a>
                  </li>
                  <li>
                    <a href="#pricing" className="hover:text-white transition-colors">
                      Gói Chuyên nghiệp (500 GB)
                    </a>
                  </li>
                  <li>
                    <a href="#pricing" className="hover:text-white transition-colors">
                      Gói Doanh nghiệp (2 TB)
                    </a>
                  </li>
                </ul>
              </div>

              <div className="space-y-3">
                <div className="text-xs font-semibold uppercase tracking-wider text-slate-300">
                  Cổng truy cập
                </div>
                <ul className="space-y-2 text-xs text-slate-400">
                  <li>
                    <Link to="/login" className="hover:text-white transition-colors">
                      Đăng nhập tài khoản
                    </Link>
                  </li>
                  <li>
                    <Link to="/register" className="hover:text-white transition-colors">
                      Đăng ký doanh nghiệp
                    </Link>
                  </li>
                  <li>
                    <a href="#register-free" className="hover:text-white transition-colors">
                      Tạo Workspace miễn phí
                    </a>
                  </li>
                </ul>
              </div>
            </div>

            <div className="border-t border-white/10">
              <div className="max-w-6xl mx-auto px-4 sm:px-6 py-4 flex flex-col sm:flex-row items-center justify-between gap-2 text-[11px] text-slate-500">
                <span>© 2026 PulseWiki AI. All rights reserved.</span>
                <span>Multi-tenant Hybrid Wiki &amp; Light DMS</span>
              </div>
            </div>
          </footer>
        </section>
      </main>
    </div>
  );
}
