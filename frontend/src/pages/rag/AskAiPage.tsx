/**
 * Trang Hỏi đáp AI Split-View (`KAN-52`, `UC-12`, `UC-13`, `UC-14`):
 * - Cột trái: Luồng hội thoại hỏi đáp tiếng Việt có bộ lọc Phòng ban / Loại tài liệu,
 *   chip trích dẫn `[1]..[n]`, cảnh báo nguồn `NEEDS_REVIEW / CONFLICT`,
 *   và thông báo chế độ tìm kiếm từ khóa khi AI tạm bận / hết hạn mức.
 * - Cột phải: Citation Viewer tải tài liệu gốc theo đúng quyền đọc, tự động tô sáng (`highlight`)
 *   và cuộn tới đoạn nguồn, hỗ trợ mở trang chi tiết hoặc Tóm tắt nhanh bằng AI.
 */

import { useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import { Link, useLocation } from "react-router-dom";
import {
  AlertTriangle,
  BookOpen,
  ExternalLink,
  Filter,
  History,
  Loader2,
  Plus,
  Send,
  Sparkles,
  Trash2,
  X,
} from "lucide-react";
import { askRag } from "../../api/rag.api";
import { getDocumentDetail, summarizeDocument } from "../../api/document.api";
import { useAuth } from "../../hooks/useAuth";
import { renderSafeMarkdownHtml } from "../../utils/markdown";
import { sanitizeHtml } from "../../utils/sanitize";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { EmptyState } from "../../components/common/EmptyState";
import { LoadingState } from "../../components/common/LoadingState";
import { StatusBadge } from "../../components/common/StatusBadge";
import type { DocumentDetail } from "../../types/document.types";
import type {
  DocumentAiSummaryResponse,
  RagAskResponse,
  RagCitation,
  RagDocTypeFilter,
} from "../../types/rag.types";

interface ChatTurn {
  id: string;
  question: string;
  response: RagAskResponse;
  askedAt: string;
}

interface RagChatSession {
  id: string;
  title: string;
  updatedAt: string;
  turns: ChatTurn[];
}

const MAX_SAVED_SESSIONS = 20;

function getStorageKey(orgId: string | null, userId: string): string {
  return `pulsewiki_rag_sessions_${orgId ?? "platform"}_${userId}`;
}

function loadSavedSessions(storageKey: string): RagChatSession[] {
  try {
    const raw = localStorage.getItem(storageKey);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function persistSessions(storageKey: string, sessions: RagChatSession[]): void {
  try {
    localStorage.setItem(storageKey, JSON.stringify(sessions.slice(0, MAX_SAVED_SESSIONS)));
  } catch {
    // Bỏ qua nếu bộ nhớ trình duyệt đầy
  }
}

const DOC_TYPE_OPTIONS: { value: RagDocTypeFilter; label: string }[] = [
  { value: "SOP", label: "Quy trình (SOP)" },
  { value: "POLICY", label: "Chính sách / Nội quy" },
  { value: "CONTRACT", label: "Hợp đồng" },
  { value: "MEETING_NOTE", label: "Biên bản họp" },
  { value: "DECISION", label: "Quyết định" },
  { value: "ANNOUNCEMENT", label: "Thông báo" },
  { value: "SCHEDULE", label: "Lịch làm việc" },
  { value: "OTHER", label: "Khác" },
];

const SUGGESTED_QUESTIONS = [
  "Giờ làm việc chính thức và lịch nghỉ lễ của công ty quy định như thế nào?",
  "Quy trình hoàn ứng và hạn mức lưu trú khách sạn khi đi công tác là bao nhiêu?",
  "Thủ tục xin nghỉ phép năm cần gửi trước bao nhiêu ngày?",
];

/** Tô sáng đoạn trích nguồn bên trong HTML đã được DOMPurify làm sạch. */
function highlightSnippetInHtml(safeHtml: string, snippet: string): string {
  if (!snippet || !snippet.trim()) {
    return safeHtml;
  }
  const cleanSnippet = snippet.replace(/\.\.\.$/, "").trim();
  const segments = cleanSnippet
    .split(/[\n.!?]+/)
    .map((s) => s.trim())
    .filter((s) => s.length >= 12);

  const candidate = segments[0] ?? cleanSnippet.slice(0, 60).trim();
  if (!candidate || candidate.length < 6) {
    return safeHtml;
  }

  const escapedRegex = candidate.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  const regex = new RegExp(`(${escapedRegex})`, "i");
  const highlighted = safeHtml.replace(
    regex,
    '<mark data-citation-highlight="true" class="px-1 py-0.5 rounded bg-ai/20 text-ink ring-1 ring-ai/40 font-medium">$1</mark>'
  );
  return sanitizeHtml(highlighted);
}

/** Trang Hỏi đáp AI Split-View. */
export function AskAiPage() {
  const { user, departments } = useAuth();
  const location = useLocation();
  const routeState = (location.state as { sessionId?: string } | null) ?? null;

  const storageKey = user ? getStorageKey(user.orgId, user.id) : "";

  const [sessions, setSessions] = useState<RagChatSession[]>(() =>
    storageKey ? loadSavedSessions(storageKey) : []
  );
  const [activeSessionId, setActiveSessionId] = useState<string>(() => {
    if (routeState?.sessionId) {
      return routeState.sessionId;
    }
    const resumeId = sessionStorage.getItem("pulsewiki_rag_resume_session");
    if (resumeId) {
      sessionStorage.removeItem("pulsewiki_rag_resume_session");
      return resumeId;
    }
    // Mặc định khi mới vào trang Hỏi đáp AI luôn bắt đầu cuộc hội thoại trống mới
    return `chat-${Date.now()}`;
  });
  const [historyOpen, setHistoryOpen] = useState(false);
  const historyPopoverRef = useRef<HTMLDivElement>(null);

  const [question, setQuestion] = useState("");
  const [departmentId, setDepartmentId] = useState("");
  const [docType, setDocType] = useState<RagDocTypeFilter | "">("");

  const activeSession = sessions.find((s) => s.id === activeSessionId) ?? null;
  const turns = activeSession?.turns ?? [];

  const [asking, setAsking] = useState(false);
  const [askError, setAskError] = useState<unknown>(null);

  const [selectedCitation, setSelectedCitation] = useState<RagCitation | null>(null);
  const [viewerDoc, setViewerDoc] = useState<DocumentDetail | null>(null);
  const [viewerLoading, setViewerLoading] = useState(false);
  const [viewerError, setViewerError] = useState<unknown>(null);

  const [summaryData, setSummaryData] = useState<DocumentAiSummaryResponse | null>(null);
  const [summarizing, setSummarizing] = useState(false);
  const [summaryError, setSummaryError] = useState<unknown>(null);

  const viewerBodyRef = useRef<HTMLDivElement>(null);
  const chatBottomRef = useRef<HTMLDivElement>(null);

  // Đồng bộ khi quay lại từ trang Chi tiết tài liệu với sessionId cụ thể
  useEffect(() => {
    if (routeState?.sessionId) {
      setActiveSessionId(routeState.sessionId);
    }
  }, [routeState?.sessionId]);

  // Lưu lịch sử hội thoại theo userId + orgId
  useEffect(() => {
    if (storageKey) {
      persistSessions(storageKey, sessions);
    }
  }, [storageKey, sessions]);

  // Đóng popover Lịch sử khi click ngoài hoặc nhấn Esc
  useEffect(() => {
    if (!historyOpen) return;
    const handlePointerDown = (event: MouseEvent) => {
      if (historyPopoverRef.current && !historyPopoverRef.current.contains(event.target as Node)) {
        setHistoryOpen(false);
      }
    };
    const handleEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape") setHistoryOpen(false);
    };
    document.addEventListener("mousedown", handlePointerDown);
    document.addEventListener("keydown", handleEscape);
    return () => {
      document.removeEventListener("mousedown", handlePointerDown);
      document.removeEventListener("keydown", handleEscape);
    };
  }, [historyOpen]);

  function handleStartNewChat() {
    setActiveSessionId(`chat-${Date.now()}`);
    setSelectedCitation(null);
    setViewerDoc(null);
    setSummaryData(null);
    setAskError(null);
    setHistoryOpen(false);
  }

  function handleSelectSession(session: RagChatSession) {
    setActiveSessionId(session.id);
    setSelectedCitation(null);
    setViewerDoc(null);
    setSummaryData(null);
    setHistoryOpen(false);
    const lastWithCitation = [...session.turns].reverse().find((t) => t.response.citations.length > 0);
    if (lastWithCitation) {
      void handleSelectCitation(lastWithCitation.response.citations[0]);
    }
  }

  function handleDeleteSession(sessionId: string) {
    setSessions((prev) => prev.filter((s) => s.id !== sessionId));
    if (activeSessionId === sessionId) {
      setActiveSessionId(`chat-${Date.now()}`);
      setSelectedCitation(null);
      setViewerDoc(null);
      setSummaryData(null);
    }
  }

  async function submitQuestion(rawQuestion: string) {
    const trimmed = rawQuestion.trim();
    if (!trimmed || asking) {
      return;
    }
    setAskError(null);
    setAsking(true);

    try {
      const response = await askRag({
        question: trimmed,
        departmentId: departmentId || null,
        docType: docType || null,
      });

      const newTurn: ChatTurn = {
        id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
        question: trimmed,
        response,
        askedAt: new Date().toLocaleTimeString("vi-VN", {
          hour: "2-digit",
          minute: "2-digit",
        }),
      };

      setSessions((prev) => {
        const existingIndex = prev.findIndex((s) => s.id === activeSessionId);
        const nowIso = new Date().toLocaleString("vi-VN", {
          day: "2-digit",
          month: "2-digit",
          hour: "2-digit",
          minute: "2-digit",
        });
        if (existingIndex >= 0) {
          const updated = [...prev];
          const target = updated[existingIndex];
          updated[existingIndex] = {
            ...target,
            updatedAt: nowIso,
            turns: [...target.turns, newTurn],
          };
          return [updated[existingIndex], ...updated.filter((_, idx) => idx !== existingIndex)];
        }
        const created: RagChatSession = {
          id: activeSessionId,
          title: trimmed.length > 65 ? `${trimmed.slice(0, 65)}...` : trimmed,
          updatedAt: nowIso,
          turns: [newTurn],
        };
        return [created, ...prev].slice(0, MAX_SAVED_SESSIONS);
      });
      setQuestion("");

      if (response.citations.length > 0) {
        void handleSelectCitation(response.citations[0]);
      }
    } catch (err) {
      setAskError(err);
    } finally {
      setAsking(false);
    }
  }

  function handleFormSubmit(event: FormEvent) {
    event.preventDefault();
    void submitQuestion(question);
  }

  async function handleSelectCitation(citation: RagCitation) {
    setSelectedCitation(citation);
    setViewerError(null);
    setSummaryData(null);
    setSummaryError(null);
    setViewerLoading(true);

    try {
      const detail = await getDocumentDetail(citation.documentId);
      setViewerDoc(detail);
    } catch (err) {
      setViewerDoc(null);
      setViewerError(err);
    } finally {
      setViewerLoading(false);
    }
  }

  async function handleSummarizeCitationDoc() {
    if (!viewerDoc || summarizing) {
      return;
    }
    setSummaryError(null);
    setSummarizing(true);
    try {
      const res = await summarizeDocument(viewerDoc.id, viewerDoc.currentVersionId ?? undefined);
      setSummaryData(res);
    } catch (err) {
      setSummaryError(err);
    } finally {
      setSummarizing(false);
    }
  }

  // Cuộn chat xuống câu trả lời mới nhất
  useEffect(() => {
    chatBottomRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [turns.length, asking]);

  // Cuộn tới đoạn trích được tô sáng trong Citation Viewer
  useEffect(() => {
    if (!viewerDoc || !selectedCitation || !viewerBodyRef.current) {
      return;
    }
    const markEl = viewerBodyRef.current.querySelector('[data-citation-highlight="true"]');
    if (markEl) {
      markEl.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  }, [viewerDoc, selectedCitation]);

  const viewerSafeHtml = useMemo(() => {
    if (!viewerDoc) {
      return "";
    }
    const baseHtml = renderSafeMarkdownHtml(viewerDoc.contentMarkdown);
    if (!selectedCitation) {
      return baseHtml;
    }
    return highlightSnippetInHtml(baseHtml, selectedCitation.snippet);
  }, [viewerDoc, selectedCitation]);

  return (
    <div className="space-y-4">
      {/* Đầu trang & Bộ lọc phạm vi */}
      <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-3 pb-3 border-b border-line">
        <div>
          <div className="flex items-center gap-2">
            <span className="w-8 h-8 rounded-xl bg-ai-soft text-ai flex items-center justify-center">
              <Sparkles className="w-4 h-4" />
            </span>
            <h1 className="text-xl font-bold text-ink">Hỏi đáp Tri thức AI</h1>
          </div>
          <p className="text-sm text-ink-muted mt-1">
            Đặt câu hỏi bằng tiếng Việt. Hệ thống chỉ truy xuất trong phạm vi tài liệu bạn được phép xem và luôn gắn trích dẫn nguồn.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={handleStartNewChat}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-ai-soft text-ai text-xs font-semibold hover:bg-ai/15 transition-colors"
          >
            <Plus className="w-3.5 h-3.5" />
            <span>Cuộc trò chuyện mới</span>
          </button>

          <div ref={historyPopoverRef} className="relative">
            <button
              type="button"
              onClick={() => setHistoryOpen((prev) => !prev)}
              aria-expanded={historyOpen}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-canvas border border-line text-xs font-medium text-ink hover:border-ai/40 transition-colors"
            >
              <History className="w-3.5 h-3.5 text-ink-muted" />
              <span>Lịch sử ({sessions.length})</span>
            </button>

            {historyOpen && (
              <div
                role="dialog"
                aria-label="Lịch sử hội thoại AI"
                className="animate-pop-in absolute right-0 mt-2 w-80 rounded-2xl bg-canvas border border-line shadow-xl shadow-ink/10 z-40 overflow-hidden"
              >
                <div className="px-3.5 py-2.5 border-b border-line bg-sidebar/60 flex items-center justify-between">
                  <span className="text-xs font-semibold text-ink">Lịch sử trò chuyện gần đây</span>
                  <button
                    type="button"
                    onClick={() => setHistoryOpen(false)}
                    aria-label="Đóng lịch sử"
                    className="p-1 rounded-lg text-ink-muted hover:text-ink"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                </div>
                <div className="max-h-72 overflow-y-auto divide-y divide-line/60">
                  {sessions.length === 0 ? (
                    <div className="p-4 text-xs text-ink-muted text-center">
                      Chưa có cuộc trò chuyện nào được lưu.
                    </div>
                  ) : (
                    sessions.map((s) => (
                      <div
                        key={s.id}
                        className={`flex items-center justify-between gap-2 px-3.5 py-2.5 hover:bg-sidebar/70 transition-colors ${
                          s.id === activeSessionId ? "bg-ai-soft/40" : ""
                        }`}
                      >
                        <button
                          type="button"
                          onClick={() => handleSelectSession(s)}
                          className="flex-1 min-w-0 text-left"
                        >
                          <div className="text-xs font-medium text-ink truncate">{s.title}</div>
                          <div className="text-[11px] text-ink-muted mt-0.5">
                            {s.turns.length} câu hỏi • {s.updatedAt}
                          </div>
                        </button>
                        <button
                          type="button"
                          onClick={() => handleDeleteSession(s.id)}
                          aria-label="Xóa cuộc trò chuyện"
                          className="p-1 rounded-lg text-ink-muted hover:text-rose-600 transition-colors shrink-0"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    ))
                  )}
                </div>
              </div>
            )}
          </div>

          <div className="flex items-center gap-1.5 text-xs text-ink-muted pl-1">
            <Filter className="w-3.5 h-3.5" />
            <span>Lọc:</span>
          </div>

          <select
            value={departmentId}
            onChange={(e) => setDepartmentId(e.target.value)}
            aria-label="Lọc theo phòng ban"
            className="px-3 py-1.5 rounded-xl bg-canvas border border-line text-xs text-ink focus:outline-none focus:border-ai"
          >
            <option value="">Tất cả phòng ban</option>
            {departments.map((dept) => (
              <option key={dept.id} value={dept.id}>
                {dept.name}
              </option>
            ))}
          </select>

          <select
            value={docType}
            onChange={(e) => setDocType(e.target.value as RagDocTypeFilter | "")}
            aria-label="Lọc theo loại tài liệu"
            className="px-3 py-1.5 rounded-xl bg-canvas border border-line text-xs text-ink focus:outline-none focus:border-ai"
          >
            <option value="">Tất cả loại tài liệu</option>
            {DOC_TYPE_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
        </div>
      </div>

      {/* Bố cục Split-View 2 cột */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* CỘT TRÁI: Khung Chat Hỏi đáp AI */}
        <section
          aria-label="Hội thoại hỏi đáp AI"
          className="lg:col-span-7 flex flex-col rounded-2xl border border-line bg-canvas shadow-sm overflow-hidden min-h-[540px] lg:h-[calc(100vh-220px)]"
        >
          <div className="flex-1 overflow-y-auto p-4 sm:p-5 space-y-5">
            {turns.length === 0 && !asking && (
              <div className="py-6 space-y-5">
                <EmptyState
                  title="Sẵn sàng giải đáp từ kho tri thức nội bộ"
                  description="Hãy đặt câu hỏi về quy trình, nội quy, chính sách hoặc biểu mẫu của công ty. Bạn có thể bấm nhanh một gợi ý bên dưới."
                />

                <div className="space-y-2 max-w-xl mx-auto">
                  <div className="text-xs font-semibold text-ink-muted uppercase tracking-wider px-1">
                    Câu hỏi gợi ý
                  </div>
                  {SUGGESTED_QUESTIONS.map((sample) => (
                    <button
                      key={sample}
                      type="button"
                      onClick={() => void submitQuestion(sample)}
                      className="w-full text-left px-3.5 py-2.5 rounded-xl border border-line bg-sidebar/60 hover:bg-ai-soft/50 hover:border-ai/40 text-sm text-ink transition-colors"
                    >
                      {sample}
                    </button>
                  ))}
                </div>
              </div>
            )}

            {turns.map((turn) => (
              <div key={turn.id} className="space-y-3">
                {/* Câu hỏi của người dùng */}
                <div className="flex justify-end">
                  <div className="max-w-[85%] rounded-2xl rounded-tr-sm bg-brand text-white px-4 py-2.5 text-sm shadow-sm">
                    <p className="whitespace-pre-wrap">{turn.question}</p>
                    <div className="text-[11px] text-white/75 mt-1 text-right">{turn.askedAt}</div>
                  </div>
                </div>

                {/* Câu trả lời AI */}
                <div className="rounded-2xl rounded-tl-sm border border-line bg-sidebar/50 p-4 space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-ai">
                        <Sparkles className="w-3.5 h-3.5" />
                        <span>PulseWiki AI</span>
                      </span>
                      {turn.response.fallbackMode === "FTS" && (
                        <StatusBadge variant="warning">Tìm kiếm từ khóa</StatusBadge>
                      )}
                      {!turn.response.hasSufficientEvidence && (
                        <StatusBadge variant="neutral">Chưa đủ nguồn xác thực</StatusBadge>
                      )}
                    </div>
                  </div>

                  <div
                    className="text-sm text-ink leading-relaxed prose-sm max-w-none"
                    dangerouslySetInnerHTML={{
                      __html: renderSafeMarkdownHtml(turn.response.answer),
                    }}
                  />

                  {!turn.response.hasSufficientEvidence && turn.response.knowledgeGapId && (
                    <div className="px-3 py-2 rounded-xl bg-canvas border border-line text-xs text-ink-muted">
                      Câu hỏi này đã được ghi nhận vào danh sách thiếu hụt tri thức để quản trị viên bổ sung tài liệu.
                    </div>
                  )}

                  {/* Thẻ trích dẫn [1]..[n] */}
                  {turn.response.citations.length > 0 && (
                    <div className="pt-2 border-t border-line/80 space-y-2">
                      <div className="text-xs font-semibold text-ink-muted">
                        Nguồn trích dẫn ({turn.response.citations.length}) — bấm để xem &amp; tô sáng đoạn gốc:
                      </div>
                      <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                        {turn.response.citations.map((citation) => {
                          const isSelected =
                            selectedCitation?.documentId === citation.documentId &&
                            selectedCitation?.index === citation.index;
                          return (
                            <button
                              key={`${turn.id}-${citation.index}-${citation.documentId}`}
                              type="button"
                              onClick={() => void handleSelectCitation(citation)}
                              className={`text-left p-2.5 rounded-xl border transition-all ${
                                isSelected
                                  ? "border-ai bg-ai-soft/60 shadow-sm"
                                  : "border-line bg-canvas hover:border-ai/40 hover:bg-sidebar"
                              }`}
                            >
                              <div className="flex items-start justify-between gap-2">
                                <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-ink line-clamp-1">
                                  <span className="px-1.5 py-0.5 rounded bg-ai text-white font-mono text-[11px] shrink-0">
                                    [{citation.index}]
                                  </span>
                                  <span className="truncate">{citation.title}</span>
                                </span>
                                <span className="text-[11px] font-mono text-ink-muted shrink-0">
                                  {citation.versionLabel}
                                </span>
                              </div>

                              <p className="text-xs text-ink-muted line-clamp-2 mt-1">
                                {citation.snippet}
                              </p>

                              {citation.statusWarning && (
                                <div className="mt-1.5 flex items-center gap-1 text-[11px] text-amber-700 font-medium">
                                  <AlertTriangle className="w-3 h-3 shrink-0" />
                                  <span className="truncate">{citation.statusWarning}</span>
                                </div>
                              )}
                            </button>
                          );
                        })}
                      </div>
                    </div>
                  )}
                </div>
              </div>
            ))}

            {asking && (
              <div className="rounded-2xl border border-line bg-sidebar/40 p-4">
                <LoadingState message="Đang tìm kiếm trong kho tri thức và tổng hợp câu trả lời..." />
              </div>
            )}

            {askError !== null && <ErrorBanner error={askError} onDismiss={() => setAskError(null)} />}
            <div ref={chatBottomRef} />
          </div>

          {/* Form nhập câu hỏi */}
          <form
            onSubmit={handleFormSubmit}
            className="p-3 sm:p-4 border-t border-line bg-sidebar/40 space-y-2"
          >
            <div className="flex items-end gap-2">
              <textarea
                value={question}
                onChange={(e) => setQuestion(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === "Enter" && !e.shiftKey) {
                    e.preventDefault();
                    void submitQuestion(question);
                  }
                }}
                maxLength={1000}
                rows={2}
                placeholder="Nhập câu hỏi tiếng Việt (VD: Hạn mức công tác phí Hà Nội)..."
                className="flex-1 resize-none px-3.5 py-2.5 rounded-xl bg-canvas border border-line text-sm text-ink placeholder:text-ink-muted focus:outline-none focus:border-ai"
              />
              <button
                type="submit"
                disabled={asking || !question.trim()}
                className="inline-flex items-center gap-1.5 px-4 py-2.5 rounded-xl bg-ai text-white text-sm font-semibold hover:opacity-95 disabled:opacity-50 transition-opacity shrink-0"
              >
                {asking ? <Loader2 className="w-4 h-4 animate-spin" /> : <Send className="w-4 h-4" />}
                <span>Gửi</span>
              </button>
            </div>
            <div className="flex items-center justify-between text-[11px] text-ink-muted px-1">
              <span>Nhấn Enter để gửi, Shift + Enter để xuống dòng.</span>
              <span>{question.length}/1000</span>
            </div>
          </form>
        </section>

        {/* CỘT PHẢI: Citation Viewer (Xem tài liệu gốc + Tô sáng đoạn nguồn + Tóm tắt AI) */}
        <aside
          aria-label="Trình xem trích dẫn gốc"
          className="lg:col-span-5 rounded-2xl border border-line bg-canvas shadow-sm overflow-hidden min-h-[420px] lg:h-[calc(100vh-220px)] flex flex-col"
        >
          <div className="px-4 py-3 border-b border-line bg-sidebar/50 flex items-center justify-between gap-2">
            <div className="flex items-center gap-2 min-w-0">
              <BookOpen className="w-4 h-4 text-ai shrink-0" />
              <span className="text-sm font-semibold text-ink truncate">
                {selectedCitation
                  ? `Trích dẫn [${selectedCitation.index}] — Tài liệu gốc`
                  : "Trình xem nguồn trích dẫn"}
              </span>
            </div>
            {viewerDoc && (
              <Link
                to={`/documents/${viewerDoc.id}`}
                state={{ fromRag: true, sessionId: activeSessionId }}
                onClick={() => sessionStorage.setItem("pulsewiki_rag_resume_session", activeSessionId)}
                className="inline-flex items-center gap-1 text-xs font-medium text-brand hover:underline shrink-0"
              >
                <span>Mở tài liệu</span>
                <ExternalLink className="w-3.5 h-3.5" />
              </Link>
            )}
          </div>

          <div ref={viewerBodyRef} className="flex-1 overflow-y-auto p-4 space-y-4">
            {!selectedCitation && (
              <EmptyState
                title="Chưa chọn trích dẫn"
                description="Khi AI trả lời, hãy bấm vào thẻ trích dẫn [1], [2]... ở cột bên trái để xem nguyên văn tài liệu gốc và đoạn được tô sáng."
              />
            )}

            {selectedCitation && viewerLoading && (
              <LoadingState message="Đang tải tài liệu gốc và xác minh quyền đọc..." />
            )}

            {selectedCitation && viewerError !== null && (
              <ErrorBanner error={viewerError} onDismiss={() => setViewerError(null)} />
            )}

            {selectedCitation && !viewerLoading && !viewerError && viewerDoc && (
              <>
                {/* Metadata tài liệu nguồn */}
                <div className="p-3.5 rounded-xl bg-sidebar/60 border border-line space-y-2">
                  <div className="flex items-start justify-between gap-2">
                    <h2 className="text-base font-bold text-ink leading-snug">{viewerDoc.title}</h2>
                    <StatusBadge
                      variant={
                        viewerDoc.status === "VERIFIED"
                          ? "success"
                          : viewerDoc.status === "NEEDS_REVIEW"
                            ? "warning"
                            : "neutral"
                      }
                    >
                      {viewerDoc.status}
                    </StatusBadge>
                  </div>

                  <div className="flex flex-wrap items-center gap-2 text-xs text-ink-muted">
                    <span className="px-2 py-0.5 rounded-md bg-canvas border border-line font-mono text-ink">
                      {viewerDoc.versionLabel}
                    </span>
                    <span>Trang {selectedCitation.pageNumber}</span>
                    {selectedCitation.sectionTitle && (
                      <span className="truncate">• {selectedCitation.sectionTitle}</span>
                    )}
                  </div>

                  {selectedCitation.statusWarning && (
                    <div className="p-2.5 rounded-lg bg-amber-50 border border-amber-200 text-xs text-amber-800 flex items-start gap-2">
                      <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
                      <span>{selectedCitation.statusWarning}</span>
                    </div>
                  )}

                  {/* Nút Tóm tắt nhanh bằng AI (UC-14) */}
                  {viewerDoc.aiIndexable && (
                    <div className="pt-1">
                      <button
                        type="button"
                        onClick={() => void handleSummarizeCitationDoc()}
                        disabled={summarizing}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-ai-soft text-ai text-xs font-semibold hover:bg-ai/15 disabled:opacity-50 transition-colors"
                      >
                        {summarizing ? (
                          <Loader2 className="w-3.5 h-3.5 animate-spin" />
                        ) : (
                          <Sparkles className="w-3.5 h-3.5" />
                        )}
                        <span>{summaryData ? "Đã tóm tắt tài liệu" : "Tóm tắt nhanh bằng AI"}</span>
                      </button>
                    </div>
                  )}
                </div>

                {summaryError !== null && (
                  <ErrorBanner error={summaryError} onDismiss={() => setSummaryError(null)} />
                )}

                {summaryData && (
                  <div className="p-3.5 rounded-xl bg-ai-soft/40 border border-ai/30 space-y-1.5">
                    <div className="flex items-center justify-between text-xs font-semibold text-ai">
                      <span>Tóm tắt AI ({summaryData.versionLabel})</span>
                      {summaryData.cached && (
                        <span className="text-[11px] font-normal text-ink-muted">Từ bộ nhớ đệm</span>
                      )}
                    </div>
                    <div
                      className="text-xs text-ink leading-relaxed"
                      dangerouslySetInnerHTML={{
                        __html: renderSafeMarkdownHtml(summaryData.summary),
                      }}
                    />
                  </div>
                )}

                {/* Nội dung tài liệu gốc đã sanitize + highlight đoạn trích */}
                <div
                  className="text-[15px] leading-[1.65] text-ink"
                  dangerouslySetInnerHTML={{ __html: viewerSafeHtml }}
                />
              </>
            )}
          </div>
        </aside>
      </div>
    </div>
  );
}
