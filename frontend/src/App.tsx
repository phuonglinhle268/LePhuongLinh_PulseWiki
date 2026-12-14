import { useEffect, useState } from "react";
import { AppShell } from "./layouts/AppShell";
import { fetchHealth, HealthStatus } from "./api/client";

export function App() {
  const [health, setHealth] = useState<HealthStatus | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    fetchHealth()
      .then(setHealth)
      .catch((err: Error) => setError(err.message));
  }, []);

  return (
    <AppShell>
      <div className="space-y-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">PulseWiki AI — Khung Dự Án Đợt 1 (P0)</h1>
          <p className="text-ink-muted text-sm mt-1">
            Nền tảng Wiki &amp; Quản trị Tri thức Nội bộ tích hợp AI (Hybrid RAG lọc quyền, Pre-LLM PII, Auto-Triage).
          </p>
        </div>

        <div className="p-4 rounded-xl border border-line bg-sidebar space-y-2 text-sm">
          <div className="font-semibold">Trạng thái kết nối Backend API</div>
          {health ? (
            <div className="flex flex-wrap gap-2">
              <span className="px-2.5 py-1 rounded-full text-xs font-medium bg-emerald-50 text-emerald-700">
                API: {health.status}
              </span>
              <span className="px-2.5 py-1 rounded-full text-xs font-medium bg-ai-soft text-ai">
                PostgreSQL: {health.database}
              </span>
              <span className="px-2.5 py-1 rounded-full text-xs font-medium bg-brand-soft text-brand">
                pgvector: {health.pgvector ? "ENABLED" : "NOT_READY"}
              </span>
            </div>
          ) : error ? (
            <div className="text-xs text-ink-muted">
              Chưa kết nối tới Backend ({error}). Hãy khởi chạy Docker PostgreSQL và Spring Boot Backend.
            </div>
          ) : (
            <div className="text-xs text-ink-muted">Đang kiểm tra kết nối...</div>
          )}
        </div>
      </div>
    </AppShell>
  );
}
