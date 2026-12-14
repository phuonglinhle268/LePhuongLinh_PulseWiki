# AGENTS.md — PulseWiki AI Playbook (Fixed Context Root)

> **Nguyên tắc mở/đóng phiên:** Đầu phiên **bắt buộc** đọc `docs/CURRENT_STATE.md` để nắm đúng tiến độ, nhánh và việc kế tiếp. Cuối mỗi nhóm/task lớn cập nhật lại `docs/CURRENT_STATE.md` (không sửa file `AGENTS.md` này trừ khi thay đổi kiến trúc nền tảng).

---

## 1. Bản đồ Context (Progressive Disclosure)
- **Trạng thái hiện tại & bàn giao:** `docs/CURRENT_STATE.md`
- **Đặc tả nghiệp vụ (Nguồn chân lý):** `docs/specs/SRS-PulseWiki-AI.md` (`v3.0`)
- **Kế hoạch Đợt 1 (`P0 Core MVP`):** `docs/plans/2026-12-14-wave1-p0-mvp-plan.md` · Jira `KAN` (`KAN-4` → `KAN-156`)
- **Kiến trúc, DB & Vòng lặp AI:** `docs/ARCHITECTURE.md`
- **Hợp đồng API, Mã HTTP, Response & Mã lỗi:** `docs/API_CONTRACT.md`
- **Quy chuẩn Git, Code BE/FE, UI Design System & Test:** `docs/CONVENTIONS.md` · UI tham khảo: `docs/design/stitch/`

---

## 2. Phạm vi & Stack Cố định
- **Sản phẩm:** Multi-tenant Hybrid Wiki + Light DMS tích hợp AI (ưu tiên hoàn tất toàn bộ **`P0 Core MVP`** trước `P1`).
- **Backend (`backend/`):** **Java 21 + Spring Boot 3 (Gradle Wrapper)** Modular Monolith (`common`, `auth`, `document`, `idp`, `rag`, `quality`, `audit`, `billing`).
- **Frontend (`frontend/`):** **ReactJS + Vite + TypeScript + Tailwind CSS** — tham khảo bố cục `docs/design/stitch/`, nội dung theo SRS `v3.0`, chi tiết design tokens xem `docs/CONVENTIONS.md`.
- **Database duy nhất:** **PostgreSQL 16 + `pgvector`** (`tsvector 'simple'` + `vector(768)` + Flyway `V1..Vn`), múi giờ JVM cố định `-Duser.timezone=Asia/Ho_Chi_Minh`.
- **Eval Harness (`eval/`):** Bộ kiểm định AI đo 0% rò rỉ quyền/tenant và độ chính xác trích dẫn.

---

## 3. 8 Quy tắc Bất biến (Review Agent BẮT BUỘC chặn PR nếu vi phạm)
1. **Multi-tenant & Chống IDOR (`BR-SEC-01`):** Lấy `org_id`, `actor_id` từ `SecurityContext` (JWT đã xác thực `token_version` & `org.status`); cấm nhận `org_id` từ client. `SYSTEM_ADMIN` cấm đọc tài liệu/RAG của công ty.
2. **Pre-filtering trong SQL (`BR-M4-01`):** Cả `FTS` và `pgvector <=>` phải dùng chung `WHERE` lọc `org_id`, quyền đọc (`PUBLIC_ORG / DEPARTMENT / RESTRICTED + ACL`), `deleted_at IS NULL`, `ai_indexable = true`, `version_status = 'CURRENT'` và ngày hiệu lực **trước** RRF/Rerank/LLM.
3. **Pre-LLM PII (`UC-20`):** Quét & che mờ PII/lương cục bộ (`PiiScannerService`) **trước** khi gọi AI API; ảnh scan nhạy cảm cấm gửi Cloud OCR; cấm ghi nội dung gốc/PII vào log và `audit_logs`.
4. **Bảo toàn Phiên bản (`BR-M2-01`):** Cập nhật/upload lại không xóa bản cũ (`SUPERSEDED`); chỉ chunks của `CURRENT` nằm trong chỉ mục RAG hoạt động.
5. **Tách Transaction khỏi HTTP AI (`BR-CONS-01`):** Không giữ DB Transaction khi gọi Gemini/Rerank. Tách `TX1` (`index_status = PENDING`) và `TX2` (`INDEXED / FAILED` + nút `Retry`).
6. **Chống Ghi đè & Nền cũ (`BR-CONS-02/03`):** Dùng `lock_version` (Optimistic Locking → `409`); Proposal gắn `base_version_id`, nếu lệch `current_version_id` → `409` và chuyển `STALE`.
7. **AI Guardrails & Fallback (`BR-CONS-05`, `NFR-AI-01`):** Bọc ngữ cảnh trong `<document_context>` (chống Prompt Injection), bắt buộc trích dẫn `[1]..[n]`, chạy Output PII Filter; AI lỗi/hết quota → fallback Keyword FTS có lọc quyền.
8. **Upload & XSS an toàn:** Kiểm tra Magic Bytes (`<= 10MB`), lưu bằng UUID key; Frontend sanitize Markdown/HTML bằng `DOMPurify`.

---

## 4. Quy trình Agentic SDLC (8 Từ khóa) & Lệnh Kiểm chứng
- **Chu trình bắt buộc cho mỗi task Jira:** `Plan (Spec-driven)` → `TDD (Red)` → `Code (Green)` → `Review & Refactor` → `Test (Harness)` → `Fixbug & Deploy (CI/CD)`.
- **Git tối thiểu:** `main` luôn xanh CI; nhánh `feat/KAN-<id>-<slug>` hoặc `fix/KAN-<id>-<slug>`; commit nguyên tử `<type>(<scope>): <mô tả> [KAN-xx]` (chi tiết & checklist xem `docs/CONVENTIONS.md`).

```bash
docker compose up -d                                # PostgreSQL 16 + pgvector
cd backend && ./gradlew test --no-daemon            # Unit + Flyway + Testcontainers (1.21.4)
cd frontend && npm ci && npm run build              # Typecheck + Production build
python eval/run_eval_harness.py --dry-run           # Kiểm tra Eval Harness
```
