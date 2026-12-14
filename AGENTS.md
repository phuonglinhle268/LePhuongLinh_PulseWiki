# AGENTS.md — PulseWiki AI Context & Playbook

> **Nguồn chân lý (Spec-driven):** `docs/specs/SRS-PulseWiki-AI.md` (`v3.0`) · **Kế hoạch Đợt 1:** `docs/plans/2026-12-14-wave1-p0-mvp-plan.md` · **Jira:** `KAN` (`KAN-4` → `KAN-156`) · **Git:** `https://github.com/phuonglinhle268/LePhuongLinh_PulseWiki`

---

## 1. Kiến trúc & Phạm vi
- **Sản phẩm:** Multi-tenant Hybrid Wiki + Light DMS tích hợp AI (ưu tiên hoàn tất toàn bộ **`P0 Core MVP`** trước khi làm `P1`).
- **Monorepo:**
  - `backend/`: **Java 21 + Spring Boot 3 (Gradle Wrapper)** Modular Monolith (`common`, `auth`, `document`, `idp`, `rag`, `quality`, `audit`, `billing`).
  - `frontend/`: **ReactJS + Vite + TypeScript + Tailwind CSS** — tham khảo bố cục tại `docs/design/stitch/` (nội dung & luồng thực tế bám SRS v3.0; màu `#FFFFFF`, `#F8F8F7`, Primary `#C85A3F`, AI Teal `#2B7A78`, font `Be Vietnam Pro`).
  - `eval/`: **AI Eval Harness** (`rag_eval_dataset.json`, `run_eval_harness.py`) đo 0% rò rỉ quyền & tỷ lệ trích dẫn đúng.
- **Database duy nhất:** **PostgreSQL 16 + `pgvector`** (`tsvector` cấu hình `'simple'` cho tiếng Việt + `vector(768)` + Flyway `V1..Vn`). Giữ chuẩn múi giờ JVM `-Duser.timezone=Asia/Ho_Chi_Minh`.

---

## 2. 8 Quy tắc Bất biến (Review Agent BẮT BUỘC chặn PR nếu vi phạm)
1. **Multi-tenant & Chống IDOR (`BR-SEC-01`):** Lấy `org_id`, `actor_id` từ `SecurityContext` (JWT đã kiểm tra `token_version`); cấm đọc `org_id` từ client request. `System Admin` cấm đọc tài liệu/RAG của công ty.
2. **Pre-filtering trong SQL (`BR-M4-01`):** Cả `FTS` và `pgvector <=>` phải dùng chung `WHERE` lọc `org_id`, quyền đọc (`PUBLIC_ORG / DEPARTMENT / RESTRICTED + ACL`), `deleted_at IS NULL`, `ai_indexable = true`, `version_status = 'CURRENT'` và ngày hiệu lực **trước** RRF/Rerank/LLM.
3. **Pre-LLM PII (`UC-20`):** Quét & che mờ PII/lương cục bộ (`PiiScannerService`) **trước** khi gọi AI API; ảnh scan khai báo nhạy cảm cấm gửi Cloud OCR; cấm ghi nội dung gốc/PII vào log và `audit_logs`.
4. **Bảo toàn Phiên bản (`BR-M2-01`):** Cập nhật/upload lại không xóa bản cũ (`SUPERSEDED`); chỉ chunks của `CURRENT` nằm trong chỉ mục RAG hoạt động.
5. **Tách Transaction khỏi HTTP AI (`BR-CONS-01`):** Không giữ DB Transaction khi gọi Gemini/Rerank. Tách `TX1` (`index_status = PENDING`) và `TX2` (`INDEXED / FAILED` + nút `Retry`).
6. **Chống Ghi đè & Nền cũ (`BR-CONS-02/03`):** Dùng `lock_version` (Optimistic Locking → `409`); Proposal gắn `base_version_id`, nếu lệch `current_version_id` → `409` và chuyển `STALE`.
7. **AI Guardrails & Fallback (`BR-CONS-05`, `NFR-AI-01`):** Bọc ngữ cảnh trong `<document_context>` (chống Prompt Injection), bắt buộc trích dẫn `[1]..[n]`, chạy Output PII Filter; AI lỗi/hết quota → fallback Keyword FTS có lọc quyền.
8. **Upload & XSS an toàn:** Kiểm tra Magic Bytes (`<= 10MB`), lưu bằng UUID key; Frontend sanitize Markdown/HTML bằng `DOMPurify`.

---

## 3. Agentic SDLC & Vòng lặp AI (8 Từ khóa)
**Chu trình cho từng task Jira:** `Plan (Spec-driven)` → `TDD (Red)` → `Code (Green)` → `Review & Refactor` → `Test (Harness)` → `Fixbug & Deploy (CI/CD)`.
- **RAG Loop (`rag/`):** `PermissionContext → Pre-filtered SQL (FTS + pgvector) → RRF (k=60) → Rerank (>= 0.45) → Isolated LLM → Output PII Filter → [Citations | Knowledge Gap | FTS Fallback]`.
- **Triage & Quality Loop (`idp/` + `quality/`):** `MagicBytes/SHA-256 → Local Extract/OCR → Local PII → Existing Doc Match (Link + 2 Choices) → 5-Criteria Scorecard → [AUTO_APPROVE | QUICK_REVIEW | STRICT_REVIEW]`.

---

## 4. Lệnh Kiểm chứng & Quy ước Git
```bash
docker compose up -d                                # PostgreSQL 16 + pgvector
cd backend && ./gradlew test --no-daemon            # Unit + Flyway + Testcontainers (1.21.4)
cd frontend && npm ci && npm run build              # Typecheck + Production build
python eval/run_eval_harness.py --dry-run           # Kiểm tra Eval Harness
```
- **Module boundary:** Chỉ giao tiếp qua `Service`/DTO công khai; không truy cập chéo `Repository` (trừ `HybridSearchRepository` JOIN `documents`).
- **Nhánh:** `main` luôn xanh CI; phát triển trên `feat/KAN-<id>-<slug>` hoặc `fix/KAN-<id>-<slug>`.
- **Commit (1 commit = 1 đầu việc gọn):** `<type>(<scope>): <mô tả ngắn> [KAN-xx]` (`type`: `feat|fix|test|refactor|chore|docs`).
- **Pre-push Gate:** Không commit `.env`, API key, `~$*.docx`, `*.tsbuildinfo`; giữ `backend/gradle/wrapper/gradle-wrapper.jar` trong Git và `gradlew` dùng `LF`.
