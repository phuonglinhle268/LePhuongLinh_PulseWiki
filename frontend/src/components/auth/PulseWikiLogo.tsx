/**
 * Biểu trưng thương hiệu (Logo Mark) thống nhất của PulseWiki.ai cho toàn hệ thống
 * (dùng chung ở AuthLayout, AppShell Header và các màn hình sau này).
 *
 * Hỗ trợ 2 kích cỡ:
 * - "md": Dùng trên trang Đăng nhập / Đăng ký Workspace.
 * - "sm": Dùng gọn gàng trên thanh Header của AppShell.
 */

interface PulseWikiLogoProps {
  /** Kích thước biểu trưng ("sm" cho Header, "md" cho trang Auth). */
  size?: "sm" | "md";
  /** Hiển thị kèm dòng phụ đề thương hiệu bên dưới. */
  showTagline?: boolean;
}

/** Logo thương hiệu PulseWiki.ai chuẩn hệ màu Terracotta & AI Teal. */
export function PulseWikiLogo({
  size = "md",
  showTagline = true,
}: PulseWikiLogoProps) {
  const isSmall = size === "sm";

  return (
    <div className={`inline-flex items-center select-none ${isSmall ? "gap-2.5" : "gap-3.5"}`}>
      {/* Biểu tượng hình học nút tri thức kết nối AI */}
      <div
        className={`relative p-[1px] bg-gradient-to-br from-[#1C1917] via-[#292524] to-[#1F3A39] shadow-md shadow-ink/15 ${
          isSmall ? "w-8 h-8 rounded-xl" : "w-11 h-11 rounded-2xl"
        }`}
      >
        <div
          className={`w-full h-full bg-gradient-to-br from-[#231F1D] to-[#1D3534] flex items-center justify-center overflow-hidden ${
            isSmall ? "rounded-[11px]" : "rounded-[15px]"
          }`}
        >
          <svg
            viewBox="0 0 40 40"
            className={isSmall ? "w-6 h-6" : "w-8 h-8"}
            fill="none"
            aria-hidden="true"
          >
            <circle
              cx="20"
              cy="20"
              r="13.5"
              stroke="url(#pw-logo-ring-shared)"
              strokeWidth="1.5"
              strokeDasharray="3 2.5"
              opacity="0.85"
            />
            <path
              d="M20 20 L11 12.5 M20 20 L30 13.5 M20 20 L27 29.5 M20 20 L11.5 27.5"
              stroke="#FAF7F2"
              strokeOpacity="0.45"
              strokeWidth="1.25"
              strokeLinecap="round"
            />
            <circle cx="11" cy="12.5" r="2.3" fill="#5EEAD4" />
            <circle cx="30" cy="13.5" r="2.2" fill="#FDE6D8" />
            <circle cx="27" cy="29.5" r="2.5" fill="#2B7A78" stroke="#FAF7F2" strokeWidth="0.8" />
            <circle cx="11.5" cy="27.5" r="1.9" fill="#E7E5E4" />
            <circle cx="20" cy="20" r="5.2" fill="url(#pw-logo-core-shared)" />
            <circle cx="20" cy="20" r="2" fill="#FFFFFF" />
            <defs>
              <linearGradient id="pw-logo-ring-shared" x1="6" y1="6" x2="34" y2="34">
                <stop offset="0%" stopColor="#E57A5E" />
                <stop offset="100%" stopColor="#3DA6A3" />
              </linearGradient>
              <linearGradient id="pw-logo-core-shared" x1="15" y1="15" x2="25" y2="25">
                <stop offset="0%" stopColor="#E57A5E" />
                <stop offset="100%" stopColor="#C85A3F" />
              </linearGradient>
            </defs>
          </svg>
        </div>
      </div>

      {/* Nhãn chữ thương hiệu */}
      <div className="leading-tight">
        <div
          className={`flex items-baseline gap-0.5 font-bold tracking-tight text-ink ${
            isSmall ? "text-[16px]" : "text-[21px]"
          }`}
        >
          <span>PulseWiki</span>
          <span className="bg-gradient-to-r from-brand to-ai bg-clip-text text-transparent">
            .ai
          </span>
        </div>
        {showTagline && !isSmall && (
          <div className="text-[11px] font-medium tracking-[0.14em] uppercase text-ink-muted mt-0.5">
            Tri thức doanh nghiệp thông minh
          </div>
        )}
      </div>
    </div>
  );
}
