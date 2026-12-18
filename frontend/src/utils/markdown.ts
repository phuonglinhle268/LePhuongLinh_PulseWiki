/**
 * Tiện ích chuyển đổi Markdown sang HTML an toàn (luôn lọc qua DOMPurify)
 * và so sánh Diff từng dòng giữa hai phiên bản tài liệu.
 */

import { sanitizeHtml } from "./sanitize";

function escapeHtml(raw: string): string {
  return raw
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
}

function formatInlineMarkdown(escapedLine: string): string {
  return escapedLine
    .replace(/`([^`]+)`/g, '<code class="px-1.5 py-0.5 rounded bg-sidebar border border-line font-mono text-[13px] text-ink">$1</code>')
    .replace(/\*\*([^*]+)\*\*/g, '<strong class="font-semibold text-ink">$1</strong>')
    .replace(/\*([^*]+)\*/g, '<em class="italic">$1</em>');
}

/**
 * Chuyển đổi văn bản Markdown sang HTML sạch (đã khử XSS bằng DOMPurify).
 */
export function renderSafeMarkdownHtml(markdown: string): string {
  if (!markdown || !markdown.trim()) {
    return "<p class=\"text-ink-muted italic\">Chưa có nội dung.</p>";
  }

  const lines = markdown.replace(/\r\n/g, "\n").split("\n");
  const blocks: string[] = [];
  let inList = false;

  const closeList = () => {
    if (inList) {
      blocks.push("</ul>");
      inList = false;
    }
  };

  for (const rawLine of lines) {
    const trimmed = rawLine.trim();
    if (!trimmed) {
      closeList();
      continue;
    }

    const escaped = escapeHtml(trimmed);
    const headingMatch = /^(#{1,3})\s+(.+)$/.exec(escaped);
    if (headingMatch) {
      closeList();
      const level = headingMatch[1].length;
      const text = formatInlineMarkdown(headingMatch[2]);
      if (level === 1) {
        blocks.push(`<h1 class="text-2xl font-bold text-ink mt-5 mb-2.5">${text}</h1>`);
      } else if (level === 2) {
        blocks.push(`<h2 class="text-xl font-semibold text-ink mt-4 mb-2">${text}</h2>`);
      } else {
        blocks.push(`<h3 class="text-base font-semibold text-ink mt-3 mb-1.5">${text}</h3>`);
      }
      continue;
    }

    const listMatch = /^[-*]\s+(.+)$/.exec(escaped);
    if (listMatch) {
      if (!inList) {
        blocks.push('<ul class="list-disc pl-6 my-2 space-y-1 text-ink">');
        inList = true;
      }
      blocks.push(`<li>${formatInlineMarkdown(listMatch[1])}</li>`);
      continue;
    }

    closeList();
    if (escaped.startsWith("&gt; ")) {
      blocks.push(
        `<blockquote class="border-l-4 border-brand/50 pl-4 py-1 my-2 text-ink-muted italic bg-sidebar/50 rounded-r-lg">${formatInlineMarkdown(escaped.slice(5))}</blockquote>`
      );
    } else {
      blocks.push(`<p class="my-2 text-ink leading-relaxed">${formatInlineMarkdown(escaped)}</p>`);
    }
  }

  closeList();
  return sanitizeHtml(blocks.join("\n"));
}

export interface DiffLine {
  type: "same" | "added" | "removed";
  text: string;
}

/**
 * So sánh từng dòng (LCS đơn giản) giữa nội dung bản cũ và bản mới để hiển thị Diff trực quan.
 */
export function computeLineDiff(beforeText: string, afterText: string): DiffLine[] {
  const a = beforeText.replace(/\r\n/g, "\n").split("\n");
  const b = afterText.replace(/\r\n/g, "\n").split("\n");

  const m = a.length;
  const n = b.length;
  const dp: number[][] = Array.from({ length: m + 1 }, () => Array<number>(n + 1).fill(0));

  for (let i = m - 1; i >= 0; i--) {
    for (let j = n - 1; j >= 0; j--) {
      if (a[i] === b[j]) {
        dp[i][j] = dp[i + 1][j + 1] + 1;
      } else {
        dp[i][j] = Math.max(dp[i + 1][j], dp[i][j + 1]);
      }
    }
  }

  const result: DiffLine[] = [];
  let i = 0;
  let j = 0;
  while (i < m && j < n) {
    if (a[i] === b[j]) {
      result.push({ type: "same", text: a[i] });
      i++;
      j++;
    } else if (dp[i + 1][j] >= dp[i][j + 1]) {
      result.push({ type: "removed", text: a[i] });
      i++;
    } else {
      result.push({ type: "added", text: b[j] });
      j++;
    }
  }
  while (i < m) {
    result.push({ type: "removed", text: a[i++] });
  }
  while (j < n) {
    result.push({ type: "added", text: b[j++] });
  }
  return result;
}
