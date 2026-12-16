/**
 * Tiện ích làm sạch HTML chống tấn công XSS bằng thư viện DOMPurify (Quy tắc bất biến #8).
 * Mọi nội dung Markdown/HTML sinh bởi người dùng hoặc AI đều bắt buộc đi qua hàm này trước khi render.
 */

import DOMPurify from "dompurify";

/**
 * Làm sạch chuỗi HTML, loại bỏ toàn bộ thẻ script/iframe/sự kiện onclick nguy hiểm.
 */
export function sanitizeHtml(dirtyHtml: string): string {
  return DOMPurify.sanitize(dirtyHtml, {
    USE_PROFILES: { html: true },
    FORBID_TAGS: ["script", "style", "iframe", "object", "embed", "form"],
    FORBID_ATTR: ["onerror", "onload", "onclick", "onmouseover"],
  });
}

/**
 * Gỡ toàn bộ thẻ HTML để lấy chuỗi văn bản thuần an toàn.
 */
export function sanitizePlainText(input: string): string {
  return DOMPurify.sanitize(input, { ALLOWED_TAGS: [], ALLOWED_ATTR: [] });
}
