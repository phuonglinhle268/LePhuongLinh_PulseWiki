import { ReactNode } from "react";
import { BookOpen, MessageSquareText, Upload, Activity, Settings, Search } from "lucide-react";

interface AppShellProps {
  children: ReactNode;
}

export function AppShell({ children }: AppShellProps) {
  return (
    <div className="min-h-screen flex flex-col bg-canvas text-ink">
      {/* Top Header */}
      <header className="h-14 border-b border-line px-4 flex items-center justify-between bg-canvas sticky top-0 z-10">
        <div className="flex items-center gap-2.5">
          <div className="w-7 h-7 rounded-lg bg-brand text-white font-bold flex items-center justify-center text-sm">
            P
          </div>
          <span className="font-semibold tracking-tight">PulseWiki AI</span>
        </div>

        <div className="hidden sm:flex items-center gap-2 px-3 py-1.5 rounded-lg bg-sidebar border border-line text-sm text-ink-muted w-80">
          <Search className="w-4 h-4" />
          <span>Tìm nhanh hoặc hỏi AI (Ctrl+K)</span>
        </div>

        <div className="flex items-center gap-2">
          <span className="px-2.5 py-1 rounded-full text-xs font-medium bg-ai-soft text-ai">
            P0 MVP Scaffold
          </span>
        </div>
      </header>

      <div className="flex flex-1">
        {/* Sidebar */}
        <aside className="w-60 border-r border-line bg-sidebar p-3 hidden md:flex flex-col gap-1 text-sm">
          <div className="px-3 py-2 rounded-lg bg-brand-soft text-brand font-medium flex items-center gap-2">
            <BookOpen className="w-4 h-4" />
            Kho Wiki nội bộ
          </div>
          <div className="px-3 py-2 rounded-lg text-ink-muted hover:bg-white flex items-center gap-2">
            <MessageSquareText className="w-4 h-4 text-ai" />
            Hỏi đáp AI (RAG)
          </div>
          <div className="px-3 py-2 rounded-lg text-ink-muted hover:bg-white flex items-center gap-2">
            <Upload className="w-4 h-4" />
            Nạp tài liệu (IDP)
          </div>
          <div className="px-3 py-2 rounded-lg text-ink-muted hover:bg-white flex items-center gap-2">
            <Activity className="w-4 h-4" />
            Sức khỏe tri thức
          </div>
          <div className="mt-auto pt-3 border-t border-line px-3 py-2 rounded-lg text-ink-muted hover:bg-white flex items-center gap-2">
            <Settings className="w-4 h-4" />
            Quản trị công ty
          </div>
        </aside>

        {/* Main Content */}
        <main className="flex-1 p-6 max-w-4xl">{children}</main>
      </div>
    </div>
  );
}
