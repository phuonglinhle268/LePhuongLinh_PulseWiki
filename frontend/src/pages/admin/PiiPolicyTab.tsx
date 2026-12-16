/**
 * Tab Chính sách bảo vệ dữ liệu nhạy cảm (PII), Chu kỳ rà soát & Hộp kiểm tra thử văn bản.
 *
 * - Quản trị Công ty có quyền chỉnh sửa & lưu chính sách xử lý PII, chu kỳ rà soát và độ chặt AI.
 * - Chủ tài liệu xem cấu hình hiện hành ở chế độ chỉ đọc và có thể chạy kiểm tra thử văn bản trực tiếp.
 */

import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  CheckCircle2,
  Loader2,
  Play,
  Save,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
} from "lucide-react";
import { getOrgSettingsApi, updateOrgSettingsApi } from "../../api/org.api";
import { scanPiiPreviewApi } from "../../api/audit.api";
import { useAuth } from "../../hooks/useAuth";
import type { PiiPolicy } from "../../types/auth.types";
import type { OrgSettings } from "../../types/org.types";
import type { PiiScanResult } from "../../types/audit.types";
import {
  PII_ACTION_LABELS,
  PII_POLICY_META,
  PII_TYPE_LABELS,
} from "../../utils/format";
import { StatusBadge } from "../../components/common/StatusBadge";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";

const PII_POLICY_ORDER: PiiPolicy[] = [
  "MASK_BEFORE_AI",
  "BLOCK",
  "RESTRICTED_NO_AI",
];

/** Các đoạn văn bản ví dụ giúp người dùng thử nhanh bộ lọc bảo vệ dữ liệu nhạy cảm. */
const SAMPLE_TEXTS = [
  {
    label: "Mẫu chứa CCCD, SĐT, STK",
    content:
      "Hồ sơ nhân sự: Nguyễn Văn An\nSố CCCD: 079095001234\nSĐT liên hệ: +84 988 111 222\nEmail cá nhân: an.nguyen@gmail.com\nSTK Vietcombank: 0011004567890",
  },
  {
    label: "Mẫu Bảng lương cá nhân",
    content:
      "BẢNG LƯƠNG THÁNG 12/2026 - PHÒNG KỸ THUẬT\nHọ tên | Mã NV | Lương cơ bản | Thực lĩnh\nNguyễn Văn An | NV01 | 25.000.000 VNĐ | 23.400.000 VNĐ",
  },
  {
    label: "Mẫu Quy định nội bộ hợp lệ",
    content:
      "QUY ĐỊNH CÔNG TÁC PHÍ NỘI BỘ\n- Mức phụ cấp lưu trú tối đa: 1.200.000 VNĐ/ngày.\n- Định mức công tác phí vé máy bay: hạng phổ thông.\n- Áp dụng chung cho toàn thể nhân sự công ty.",
  },
];

/** Tab cấu hình Bảo vệ dữ liệu nhạy cảm & Chu kỳ rà soát tri thức. */
export function PiiPolicyTab() {
  const { user, refreshOrgSettings } = useAuth();
  const isAdmin = user?.role === "COMPANY_ADMIN";

  const [settings, setSettings] = useState<OrgSettings | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<unknown>(null);

  // Biểu mẫu cấu hình tổ chức
  const [piiPolicy, setPiiPolicy] = useState<PiiPolicy>("MASK_BEFORE_AI");
  const [reviewCycleDays, setReviewCycleDays] = useState<number>(180);
  const [ragMinRerankScore, setRagMinRerankScore] = useState<number>(0.45);
  const [allowedEmailDomain, setAllowedEmailDomain] = useState<string>("");
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<unknown>(null);
  const [saveSuccess, setSaveSuccess] = useState<string | null>(null);

  // Hộp kiểm tra thử dữ liệu nhạy cảm
  const [sampleContent, setSampleContent] = useState<string>(SAMPLE_TEXTS[0].content);
  const [overridePolicy, setOverridePolicy] = useState<PiiPolicy | "ORG_DEFAULT">("ORG_DEFAULT");
  const [enforceBlock, setEnforceBlock] = useState<boolean>(false);
  const [scanning, setScanning] = useState<boolean>(false);
  const [scanResult, setScanResult] = useState<PiiScanResult | null>(null);
  const [scanError, setScanError] = useState<unknown>(null);
  const [sampleFieldError, setSampleFieldError] = useState<string | undefined>(undefined);

  const loadSettings = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      const data = await getOrgSettingsApi();
      setSettings(data);
      setPiiPolicy(data.piiPolicy);
      setReviewCycleDays(data.reviewCycleDays);
      setRagMinRerankScore(data.ragMinRerankScore);
      setAllowedEmailDomain(data.allowedEmailDomain ?? "");
    } catch (err) {
      setLoadError(err);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadSettings();
  }, [loadSettings]);

  async function handleSaveSettings(event: FormEvent) {
    event.preventDefault();
    if (!isAdmin) return;
    setSaveError(null);
    setSaveSuccess(null);

    if (reviewCycleDays < 7 || reviewCycleDays > 365) {
      setSaveError(new Error("Chu kỳ rà soát tài liệu phải từ 7 đến 365 ngày."));
      return;
    }
    if (ragMinRerankScore < 0.3 || ragMinRerankScore > 0.8) {
      setSaveError(new Error("Mức độ chặt chẽ của AI phải nằm trong khoảng 30% đến 80%."));
      return;
    }

    setSaving(true);
    try {
      const updated = await updateOrgSettingsApi({
        piiPolicy,
        reviewCycleDays,
        ragMinRerankScore,
        allowedEmailDomain: allowedEmailDomain.trim() || null,
      });
      setSettings(updated);
      setSaveSuccess("Đã lưu chính sách bảo vệ dữ liệu và cấu hình quản trị thành công.");
      await refreshOrgSettings();
    } catch (err) {
      setSaveError(err);
    } finally {
      setSaving(false);
    }
  }

  async function handleRunPiiScan() {
    setScanError(null);
    setScanResult(null);

    if (!sampleContent.trim()) {
      setSampleFieldError("Vui lòng nhập nội dung văn bản cần kiểm tra.");
      return;
    }
    setSampleFieldError(undefined);

    setScanning(true);
    try {
      const result = await scanPiiPreviewApi({
        content: sampleContent,
        overridePolicy: overridePolicy === "ORG_DEFAULT" ? undefined : overridePolicy,
        enforce: enforceBlock,
      });
      setScanResult(result);
    } catch (err) {
      setScanError(err);
    } finally {
      setScanning(false);
    }
  }

  if (loading) {
    return <LoadingState message="Đang tải chính sách bảo vệ dữ liệu..." />;
  }

  if (loadError !== null) {
    return <ErrorBanner error={loadError} />;
  }

  return (
    <div className="space-y-8">
      {/* PHẦN 1: Cấu hình chính sách công ty */}
      <form onSubmit={handleSaveSettings} className="space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
          <div>
            <h2 className="text-lg font-semibold text-ink">
              Chính sách bảo vệ dữ liệu nhạy cảm &amp; Chu kỳ rà soát
            </h2>
            <p className="text-xs text-ink-muted mt-0.5">
              Tuân thủ NĐ 13/2023/NĐ-CP — mọi tài liệu đều được quét bảo vệ dữ liệu cá nhân trực
              tiếp tại máy chủ trước khi AI xử lý.
            </p>
          </div>
          {!isAdmin && <StatusBadge variant="neutral">Chế độ chỉ đọc</StatusBadge>}
        </div>

        {saveError !== null && (
          <ErrorBanner error={saveError} onDismiss={() => setSaveError(null)} />
        )}

        {saveSuccess && (
          <div className="animate-pop-in rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800 flex items-center gap-2">
            <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
            <span>{saveSuccess}</span>
          </div>
        )}

        {/* 3 thẻ lựa chọn chính sách bảo vệ PII */}
        <div className="space-y-2.5">
          <label className="block text-sm font-semibold text-ink">
            Cách xử lý khi phát hiện dữ liệu cá nhân hoặc bảng lương
          </label>
          <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5">
            {PII_POLICY_ORDER.map((policy) => {
              const meta = PII_POLICY_META[policy];
              const selected = piiPolicy === policy;
              return (
                <button
                  key={policy}
                  type="button"
                  disabled={!isAdmin}
                  onClick={() => setPiiPolicy(policy)}
                  className={`p-4 rounded-2xl border text-left transition-all duration-150 space-y-2 ${
                    selected
                      ? "border-brand bg-brand-soft/45 ring-1 ring-brand/25 shadow-sm"
                      : "border-line bg-canvas hover:bg-sidebar/60 hover:border-ink/20"
                  } disabled:cursor-default`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <StatusBadge variant={selected ? "brand" : "neutral"}>
                      {meta.badge}
                    </StatusBadge>
                    <span
                      className={`w-4 h-4 rounded-full border flex items-center justify-center ${
                        selected ? "border-brand bg-brand" : "border-line bg-canvas"
                      }`}
                    >
                      {selected && <span className="w-1.5 h-1.5 rounded-full bg-white" />}
                    </span>
                  </div>
                  <div className="text-sm font-semibold text-ink pt-0.5">{meta.title}</div>
                  <p className="text-xs text-ink-muted leading-relaxed">{meta.description}</p>
                </button>
              );
            })}
          </div>
        </div>

        {/* Các tham số vận hành */}
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4 p-5 rounded-2xl border border-line bg-sidebar/50">
          <div className="space-y-1.5">
            <label htmlFor="review-cycle" className="block text-xs font-semibold text-ink">
              Chu kỳ rà soát tài liệu (ngày)
            </label>
            <input
              id="review-cycle"
              type="number"
              min={7}
              max={365}
              disabled={!isAdmin}
              value={reviewCycleDays}
              onChange={(e) => setReviewCycleDays(Number(e.target.value))}
              className="w-full rounded-xl border border-line bg-canvas px-3.5 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-brand/20 focus:border-brand disabled:bg-surface-container"
            />
            <p className="text-[11px] text-ink-muted">
              Từ 7 đến 365 ngày. Tài liệu quá hạn sẽ tự động nhắc chủ sở hữu kiểm tra lại.
            </p>
          </div>

          <div className="space-y-1.5">
            <label htmlFor="rag-threshold" className="block text-xs font-semibold text-ink">
              Độ chặt nguồn trích dẫn AI ({Math.round(ragMinRerankScore * 100)}%)
            </label>
            <div className="flex items-center gap-3 pt-1">
              <input
                id="rag-threshold"
                type="range"
                min={0.3}
                max={0.8}
                step={0.05}
                disabled={!isAdmin}
                value={ragMinRerankScore}
                onChange={(e) => setRagMinRerankScore(Number(e.target.value))}
                className="flex-1 accent-ai"
              />
              <span className="font-mono text-xs px-2.5 py-1 rounded-lg bg-canvas border border-line text-ink font-medium">
                {Math.round(ragMinRerankScore * 100)}%
              </span>
            </div>
            <p className="text-[11px] text-ink-muted">
              Ngưỡng càng cao, trợ lý AI càng chỉ trả lời khi tìm thấy tài liệu thật sự khớp.
            </p>
          </div>

          <div className="space-y-1.5">
            <label htmlFor="allowed-domain" className="block text-xs font-semibold text-ink">
              Tên miền email được phép (tùy chọn)
            </label>
            <input
              id="allowed-domain"
              type="text"
              disabled={!isAdmin}
              value={allowedEmailDomain}
              onChange={(e) => setAllowedEmailDomain(e.target.value)}
              placeholder="VD: congty.vn"
              className="w-full rounded-xl border border-line bg-canvas px-3.5 py-2 text-sm text-ink focus:outline-none focus:ring-2 focus:ring-brand/20 focus:border-brand disabled:bg-surface-container"
            />
            <p className="text-[11px] text-ink-muted">
              Để trống nếu cho phép mọi email công việc tham gia theo lời mời.
            </p>
          </div>
        </div>

        {isAdmin && (
          <div className="flex items-center justify-between pt-1">
            <div className="text-xs text-ink-muted">
              Mã tham gia nội bộ:{" "}
              <code className="font-mono font-semibold text-ink px-1.5 py-0.5 rounded bg-sidebar border border-line">
                {settings?.joinCode}
              </code>
            </div>
            <button
              type="submit"
              disabled={saving}
              className="btn-editorial-primary inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] hover:brightness-105 text-white text-sm font-semibold shadow-md shadow-brand/20 disabled:opacity-60 transition-all"
            >
              {saving ? (
                <Loader2 className="w-4 h-4 animate-spin" />
              ) : (
                <Save className="w-4 h-4" />
              )}
              <span>Lưu cấu hình tổ chức</span>
            </button>
          </div>
        )}
      </form>

      {/* PHẦN 2: Hộp kiểm tra thử bộ lọc dữ liệu nhạy cảm */}
      <section className="pt-6 border-t border-line space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-ai-soft text-ai flex items-center justify-center shrink-0">
              <ShieldCheck className="w-4 h-4" />
            </div>
            <div>
              <h3 className="text-base font-semibold text-ink">
                Kiểm tra thử bộ lọc dữ liệu nhạy cảm
              </h3>
              <p className="text-xs text-ink-muted">
                Dán văn bản mẫu để xem trước cách hệ thống phát hiện và che mờ dữ liệu cá nhân.
                Nội dung thử nghiệm không bị lưu trữ.
              </p>
            </div>
          </div>

          <div className="flex flex-wrap gap-1.5">
            {SAMPLE_TEXTS.map((preset) => (
              <button
                key={preset.label}
                type="button"
                onClick={() => {
                  setSampleContent(preset.content);
                  setSampleFieldError(undefined);
                  setScanResult(null);
                  setScanError(null);
                }}
                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-line bg-sidebar hover:border-ai/60 hover:bg-ai-soft/40 text-xs text-ink transition-colors"
              >
                <Sparkles className="w-3 h-3 text-ai" />
                <span>{preset.label}</span>
              </button>
            ))}
          </div>
        </div>

        <div className="rounded-2xl border border-line/80 bg-white/95 p-5 space-y-4 shadow-[0_12px_32px_-16px_rgba(28,25,23,0.08)]">
          <div className="space-y-1.5">
            <textarea
              rows={5}
              value={sampleContent}
              onChange={(e) => {
                setSampleContent(e.target.value);
                if (sampleFieldError) setSampleFieldError(undefined);
              }}
              placeholder="Dán đoạn văn bản muốn kiểm tra CCCD, SĐT, Email cá nhân, STK, MST hoặc Bảng lương..."
              className={`w-full rounded-xl border bg-sidebar/40 px-3.5 py-2.5 text-sm font-mono text-ink focus:outline-none focus:ring-2 ${
                sampleFieldError
                  ? "border-rose-400 focus:border-rose-500 focus:ring-rose-200/70"
                  : "border-line focus:ring-ai/30 focus:border-ai"
              }`}
            />
            {sampleFieldError && (
              <p role="alert" className="text-xs text-rose-600">
                {sampleFieldError}
              </p>
            )}
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex flex-wrap items-center gap-3">
              <div className="flex items-center gap-2 text-xs">
                <span className="text-ink-muted font-medium">Chế độ mô phỏng:</span>
                <select
                  value={overridePolicy}
                  onChange={(e) =>
                    setOverridePolicy(e.target.value as PiiPolicy | "ORG_DEFAULT")
                  }
                  className="rounded-lg border border-line bg-canvas px-2.5 py-1.5 text-xs text-ink"
                >
                  <option value="ORG_DEFAULT">
                    Theo cấu hình công ty (
                    {settings ? PII_POLICY_META[settings.piiPolicy].shortLabel : "Mặc định"})
                  </option>
                  <option value="MASK_BEFORE_AI">Che mờ tự động trước khi gửi AI</option>
                  <option value="BLOCK">Chặn tải lên khi phát hiện PII</option>
                  <option value="RESTRICTED_NO_AI">Đánh dấu Mật &amp; tách khỏi AI</option>
                </select>
              </div>

              <label className="flex items-center gap-1.5 text-xs text-ink cursor-pointer select-none">
                <input
                  type="checkbox"
                  checked={enforceBlock}
                  onChange={(e) => setEnforceBlock(e.target.checked)}
                  className="accent-brand rounded"
                />
                <span>Áp dụng chặn ngay nếu vi phạm</span>
              </label>
            </div>

            <button
              type="button"
              disabled={scanning}
              onClick={handleRunPiiScan}
              className="btn-editorial-primary inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-gradient-to-r from-ai to-[#226462] hover:brightness-105 text-white text-sm font-semibold shadow-md shadow-ai/20 disabled:opacity-60 transition-all"
            >
              {scanning ? (
                <Loader2 className="w-4 h-4 animate-spin" />
              ) : (
                <Play className="w-4 h-4" />
              )}
              <span>Kiểm tra ngay</span>
            </button>
          </div>

          {scanError !== null && (
            <ErrorBanner
              error={scanError}
              title="Tài liệu đã bị chặn theo chính sách bảo mật"
              onDismiss={() => setScanError(null)}
            />
          )}

          {scanResult && (
            <div className="animate-pop-in rounded-xl border border-line bg-sidebar/50 p-4 space-y-4">
              <div className="flex flex-wrap items-center gap-2">
                <StatusBadge
                  variant={
                    scanResult.actionTaken === "NONE"
                      ? "success"
                      : scanResult.actionTaken === "BLOCKED"
                        ? "danger"
                        : "warning"
                  }
                >
                  {PII_ACTION_LABELS[scanResult.actionTaken]}
                </StatusBadge>
                <StatusBadge variant="ai">
                  Chính sách: {PII_POLICY_META[scanResult.appliedPolicy].shortLabel}
                </StatusBadge>
                <StatusBadge variant={scanResult.aiAllowed ? "success" : "danger"}>
                  {scanResult.aiAllowed
                    ? "Được phép dùng cho AI (bản đã làm sạch)"
                    : "Không cho phép gửi sang AI"}
                </StatusBadge>
                {scanResult.forceRestricted && (
                  <StatusBadge variant="danger">Đánh dấu tài liệu Mật</StatusBadge>
                )}
                {scanResult.payrollDetected && (
                  <StatusBadge variant="danger">Phát hiện Bảng lương cá nhân</StatusBadge>
                )}
              </div>

              {/* Danh sách cảnh báo an toàn */}
              {scanResult.flags.length > 0 ? (
                <div className="space-y-2">
                  <div className="text-xs font-semibold text-ink flex items-center gap-1.5">
                    <ShieldAlert className="w-4 h-4 text-amber-600" />
                    <span>Các mục dữ liệu nhạy cảm được phát hiện:</span>
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                    {scanResult.flags.map((flag) => (
                      <div
                        key={flag.type}
                        className="p-3 rounded-xl bg-canvas border border-line text-xs space-y-0.5"
                      >
                        <div className="flex items-center justify-between font-semibold text-ink">
                          <span>{PII_TYPE_LABELS[flag.type]}</span>
                          <span className="text-brand">{flag.count} vị trí</span>
                        </div>
                        <div className="text-ink-muted">{flag.description}</div>
                        <div className="text-[11px] font-mono text-ink-muted">
                          Tại dòng: {flag.lineNumbers.join(", ")}
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              ) : (
                <p className="text-xs text-emerald-700 font-medium">
                  Không phát hiện thông tin cá nhân nhạy cảm hay bảng lương trong văn bản này.
                </p>
              )}

              {/* Bản văn bản đã che mờ sẵn sàng gửi AI */}
              {scanResult.sanitizedTextForAi !== null && (
                <div className="space-y-1.5">
                  <div className="text-xs font-semibold text-ink">
                    Bản văn bản an toàn sau khi che mờ:
                  </div>
                  <pre className="p-3.5 rounded-xl bg-canvas border border-line text-xs font-mono text-ink whitespace-pre-wrap break-words">
                    {scanResult.sanitizedTextForAi}
                  </pre>
                </div>
              )}
            </div>
          )}
        </div>
      </section>
    </div>
  );
}
