/**
 * Khung bố cục xác thực (AuthLayout) cho trang Đăng nhập và Đăng ký Workspace.
 *
 * Triết lý thiết kế (Fresh Warm Editorial nâng cấp):
 * - Nền chuyển sắc đa lớp có chiều sâu kèm mạng lưới tri thức xuyên suốt toàn màn hình.
 * - Gỡ bỏ hoàn toàn các thẻ phụ rườm rà, mở rộng khoảng thở và đặt hình minh họa Mạng Tri thức AI
 *   làm điểm nhấn thị giác bên trái.
 * - Form Đăng nhập / Đăng ký nổi khối trắng tinh ở trung tâm chú ý bên phải với đổ bóng mềm và dải nhấn thương hiệu.
 */

import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import { ArrowLeft } from "lucide-react";
import { PulseWikiLogo } from "../components/auth/PulseWikiLogo";
import {
  AiKnowledgeGraphArtwork,
  AuthAmbientBackdrop,
} from "../components/auth/AiKnowledgeGraphCanvas";

interface AuthLayoutProps {
  title: string;
  subtitle: string;
  children: ReactNode;
  footer?: ReactNode;
}

/** Khung bố cục toàn màn hình có chiều sâu cho Đăng nhập & Đăng ký Workspace. */
export function AuthLayout({ title, subtitle, children, footer }: AuthLayoutProps) {
  return (
    <div className="relative min-h-screen bg-auth-atmosphere flex flex-col overflow-x-hidden">
      {/* Lớp nền có chiều sâu & chòm sao kết nối xuyên suốt phía sau Form */}
      <AuthAmbientBackdrop />

      {/* Thanh thương hiệu trên cùng + nút quay về trang giới thiệu Landing */}
      <header className="relative z-10 w-full max-w-[1320px] mx-auto px-6 sm:px-10 lg:px-14 pt-6 sm:pt-8">
        <div className="flex items-center justify-between gap-4">
          <Link
            to="/"
            title="Về trang giới thiệu PulseWiki AI"
            className="inline-flex items-center rounded-xl transition-opacity hover:opacity-85"
          >
            <PulseWikiLogo showTagline />
          </Link>
          <div className="flex items-center gap-3">
            <div className="hidden md:flex items-center gap-2 text-xs text-ink-muted/90">
              <span className="w-2 h-2 rounded-full bg-ai animate-pulse" />
              <span>Bảo mật dữ liệu theo NĐ 13/2023/NĐ-CP</span>
            </div>
            <Link
              to="/"
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-line bg-white/80 backdrop-blur-sm text-xs font-medium text-ink hover:bg-canvas hover:border-brand/40 transition-all shadow-sm"
            >
              <ArrowLeft className="w-3.5 h-3.5 text-brand" />
              <span>Trang giới thiệu</span>
            </Link>
          </div>
        </div>
      </header>

      {/* Nội dung chính: Minh họa AI thoáng bên trái + Form trung tâm nổi bật bên phải */}
      <main className="relative z-10 flex-1 w-full max-w-[1320px] mx-auto px-6 sm:px-10 lg:px-14 py-8 lg:py-6 grid grid-cols-1 lg:grid-cols-12 gap-10 lg:gap-12 items-center">
        {/* Vùng trái: Khoảng thở rộng + Thông điệp cô đọng + Hình minh họa Mạng Tri thức AI */}
        <section className="hidden lg:flex lg:col-span-7 flex-col justify-center space-y-6 pr-4 animate-fade-up">
          <div className="space-y-3 max-w-xl">
            <h2 className="text-[32px] xl:text-[36px] font-bold tracking-tight text-ink leading-[1.22]">
              Kết nối mọi tri thức nội bộ bằng{" "}
              <span className="bg-gradient-to-r from-brand via-[#B94E35] to-ai bg-clip-text text-transparent">
                Trí tuệ Nhân tạo
              </span>
            </h2>
            <p className="text-[15px] text-ink-muted leading-relaxed max-w-lg">
              Tra cứu tài liệu tức thì với trích dẫn minh bạch, tự động bảo vệ dữ liệu nhạy cảm
              và phân quyền chính xác theo từng phòng ban.
            </p>
          </div>

          {/* Hình minh họa Mạng Tri thức AI — không đóng khung card để hòa liền vào nền */}
          <div className="py-1">
            <AiKnowledgeGraphArtwork />
          </div>

          {/* 3 điểm nhấn cô đọng dạng dòng ngang tinh gọn (không dùng thẻ nặng nề) */}
          <div className="flex flex-wrap items-center gap-x-6 gap-y-2 text-xs font-medium text-ink-muted pt-1">
            <span className="inline-flex items-center gap-2">
              <span className="w-1.5 h-1.5 rounded-full bg-brand" />
              Phân quyền theo phòng ban
            </span>
            <span className="inline-flex items-center gap-2">
              <span className="w-1.5 h-1.5 rounded-full bg-ai" />
              Che mờ PII trước khi gửi AI
            </span>
            <span className="inline-flex items-center gap-2">
              <span className="w-1.5 h-1.5 rounded-full bg-ink/50" />
              Nhật ký kiểm toán bất biến
            </span>
          </div>
        </section>

        {/* Vùng phải: Thẻ Form nổi khối là trung tâm chú ý chính của màn hình */}
        <section className="lg:col-span-5 flex flex-col items-center justify-center w-full">
          <div className="w-full max-w-[448px] space-y-5 animate-fade-up">
            <div className="relative bg-white/95 backdrop-blur-xl rounded-[24px] border border-white ring-1 ring-ink/[0.07] shadow-[0_26px_70px_-18px_rgba(28,25,23,0.16),0_6px_20px_-6px_rgba(200,90,63,0.08)] overflow-hidden">
              {/* Dải nhấn chuyển sắc thương hiệu Terracotta -> AI Teal mảnh phía trên cùng */}
              <div
                aria-hidden="true"
                className="h-1 w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai"
              />

              <div className="p-7 sm:p-9 space-y-6">
                <div className="space-y-1.5">
                  <h1 className="text-2xl font-bold tracking-tight text-ink">{title}</h1>
                  <p className="text-sm text-ink-muted leading-relaxed">{subtitle}</p>
                </div>

                {children}
              </div>
            </div>

            {footer && <div className="text-center text-sm text-ink-muted">{footer}</div>}
          </div>
        </section>
      </main>

      {/* Chân trang tối giản */}
      <footer className="relative z-10 w-full max-w-[1320px] mx-auto px-6 sm:px-10 lg:px-14 pb-6 pt-2 flex items-center justify-between text-xs text-ink-muted/80">
        <span>© 2026 PulseWiki AI</span>
        <span className="hidden sm:inline">Kho tri thức &amp; Trợ lý AI cho doanh nghiệp</span>
      </footer>
    </div>
  );
}
