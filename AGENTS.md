# AGENTS.md — PulseWiki AI Engineering Context & Playbook

> **Mục đích:** Tệp ngữ cảnh nguồn (Context Engineering) bắt buộc cho mọi Coding Agent, Review Agent và kỹ sư khi làm việc trên dự án **PulseWiki AI**. Mọi quyết định kỹ thuật đều phải đối chiếu với nguồn chân lý tại `docs/specs/SRS-PulseWiki-AI.md` (`v3.0`).

---

## 1. Kiến trúc & Phạm vi hệ thống
- **Mô hình:** Multi-tenant Internal Wiki & Light DMS tích hợp AI (Hybrid RAG + IDP + Auto-Triage + Change Proposal).
- **Cấu trúc Monorepo:**
  - `backend/` — **Java 21 + Spring Boot 3 Modular Monolith** (1 ứng dụng duy nhất chia module chặt: `common`, `auth`, `document`, `idp`, `rag`, `quality`, `audit`, `billing`).
  - `frontend/` — **ReactJS + Vite + TypeScript + Tailwind CSS** (hệ màu Clean White `#FFFFFF` / `#F8F8F7`, Primary Fresh Terracotta `#C85A3F`, AI Accent Clean Teal `#2B7A78`, Font `Be Vietnam Pro`).
  - `docs/` — Đặc tả `specs/SRS-PulseWiki-AI.md` (Single Source of Truth), thiết kế tham khảo `design/stitch/` (đồng bộ từ Stitch project `1354168836420804943` — dùng làm chuẩn bố cục/thẩm mỹ, nội dung thực tế bám SRS v3.0) và kế hoạch `plans/2026-12-14-wave1-p0-mvp-plan.md`.
  - `eval/` — **AI Eval Harness** (`rag_eval_dataset.json`, `run_eval_harness.py`) tự động chấm độ chính xác trích dẫn và 0% rò rỉ quyền.
- **Cơ sở dữ liệu duy nhất:** **PostgreSQL 16 + `pgvector`** (Full-Text `tsvector` + Vector `vector(768)` trong cùng 1 DB; quản lý schema bằng Flyway).
- **Quản lý công việc:** Jira Project `KAN` (`https://phuonglinhle.atlassian.net/browse/KAN-4` → `KAN-62`), ưu tiên hoàn thành trọn **Đợt 1 (`P0 Core MVP`)** trước khi mở rộng `P1`.

---

## 2. Quy tắc Bất biến về Bảo mật & Tính nhất quán (Hard Rules)
Mọi PR / Review Agent **BẮT BUỘC từ chối** nếu vi phạm bất kỳ quy tắc nào dưới đây:

1. **Cô lập Multi-tenant & Chống IDOR (`BR-SEC-01`):**
   - `org_id` và `actor_id` **chỉ được lấy từ `SecurityContext` (JWT đã xác thực `token_version`)** — tuyệt đối không tin `org_id` gửi từ client request body hoặc query params.
   - `System Admin` không có quyền đọc tài liệu hay gọi RAG vào dữ liệu nội bộ của các công ty.
2. **Pre-filtering Bắt buộc trong SQL (`BR-M4-01`):**
   - Cả 2 truy vấn Hybrid Search (`FTS` và `pgvector <=>`) phải dùng chung mệnh đề SQL `WHERE` lọc cứng `org_id`, quyền đọc (`PUBLIC_ORG / DEPARTMENT / RESTRICTED + ACL`), `deleted_at IS NULL`, `ai_indexable = true`, `version_status = 'CURRENT'` và ngày hiệu lực **TRƯỚC** khi gộp RRF / Rerank / gọi LLM.
   - Không bao giờ lọc quyền ở tầng ứng dụng sau khi AI đã đọc ngữ cảnh.
3. **Bảo vệ PII Cục bộ Pre-LLM (`UC-20` & `BR-DATA-01`):**
   - Quét & che mờ dữ liệu cá nhân/bảng lương (`PiiScannerService`) **cục bộ tại Java Backend TRƯỚC KHI gọi bất kỳ API AI bên ngoài nào**.
   - File ảnh scan đã khai báo nhạy cảm **không được gửi sang Gemini Cloud OCR**.
   - Tuyệt đối không in nội dung tài liệu hay chuỗi PII thô ra application log hoặc `audit_logs`.
4. **Bảo toàn Phiên bản (`BR-M2-01`):**
   - Khi cập nhật / upload lại tài liệu, **tuyệt đối không xóa phiên bản cũ**: bản cũ chuyển `SUPERSEDED` (giữ nguyên file gốc & nội dung), bản mới duyệt trở thành `CURRENT`. Chỉ chunks của `CURRENT` nằm trong chỉ mục RAG hoạt động.
5. **Tách DB Transaction khỏi HTTP AI (`BR-CONS-01`):**
   - Không mở PostgreSQL Transaction trong lúc gọi Gemini/Rerank API. Tách `TX1` (lưu DB + `index_status = PENDING`) và `TX2` (lưu chunks + `index_status = INDEXED / FAILED` kèm khả năng Retry).
6. **Chống Ghi đè & Duyệt Nền cũ (`BR-CONS-02`, `BR-CONS-03`):**
   - Dùng Optimistic Locking (`lock_version`) trên `documents` và `change_proposals`.
   - Proposal gắn `base_version_id`; nếu `document.current_version_id != proposal.base_version_id` thì trả `409 Conflict` và chuyển Proposal sang `STALE`.
7. **Suy giảm êm & Guardrails AI (`BR-CONS-05`, `NFR-AI-01`):**
   - Mọi câu trả lời RAG bọc nguồn trong `<document_context>` (chống Prompt Injection), bắt buộc trích dẫn `[1]..[n]`, chạy Output PII Guardrail lần cuối.
   - Nếu AI API lỗi hoặc hết hạn mức → tự fallback sang Keyword FTS Search có lọc quyền.
8. **Chống XSS & Upload an toàn:**
   - Validate Magic Bytes (MIME thật) + giới hạn `<= 10MB` + lưu bằng UUID key.
   - Frontend bắt buộc sanitize nội dung Markdown/HTML bằng `DOMPurify`.

---

## 3. Quy trình Agentic SDLC Chuẩn (8 Từ khóa Cốt lõi)
Mỗi task Jira (`KAN-5` → `KAN-62`) bắt buộc thực thi đủ vòng 6 bước:

```text
1. Plan (Spec-driven)   -> Đọc mục UC & AT liên quan trong docs/specs/SRS-PulseWiki-AI.md
2. TDD (Red)            -> Viết Test Case thất bại trước (JUnit 5 + Testcontainers / Vitest)
3. Code (Green)         -> Viết code tối giản đúng kiến trúc Modular Monolith để pass test
4. Review & Refactor    -> Tự review độc lập (soi IDOR, SQL WHERE, PII log, transaction dài) & dọn code
5. Test (Harness)       -> Chạy toàn bộ Test Harness (./gradlew test, npm run build) & AI Eval Harness (eval/)
6. Fixbug & Deployment  -> Xử lý dứt điểm lỗi, commit chuẩn conventional & đẩy CI/CD (GitHub Actions)
```

### Kiến trúc Agentic Loop bên trong sản phẩm
- **RAG Verification Loop (`rag/`):** `PermissionContext -> Hybrid Pre-filtered SQL (FTS + pgvector) -> RRF (k=60) -> Rerank (>= 0.45) -> Context-Isolated LLM -> Output PII Guardrail -> [Citation Answer | Knowledge Gap | FTS Fallback]`.
- **Document Triage & Quality Loop (`idp/` + `quality/`):** `MagicBytes/Hash -> Local Extract/OCR -> Local Pre-LLM PII -> Existing Doc Match (Link + 2 Choices) -> 5-Criteria Scorecard -> Route (AUTO_APPROVE / QUICK_REVIEW / STRICT_REVIEW)`.

---

## 4. Lệnh Kiểm chứng Nhanh (Verification Commands)
```bash
# 1. Khởi chạy PostgreSQL 16 + pgvector cục bộ
docker compose up -d

# 2. Chạy Backend Build & Test Harness (JUnit 5 + Testcontainers)
cd backend && ./gradlew test

# 3. Chạy Frontend Typecheck & Build
cd frontend && npm ci && npm run build

# 4. Chạy AI Eval Harness (khi Backend đang chạy)
python eval/run_eval_harness.py --base-url http://localhost:8080
```

## 5. Quy ước Code, Git & Đẩy mã nguồn (Git Conventions)
- **Repository cố định:** `https://github.com/phuonglinhle268/LePhuongLinh_PulseWiki`
- **Module boundary:** Module khác chỉ giao tiếp qua `Service` interface / DTO công khai, không truy cập trực tiếp `Repository` của module khác (trừ `HybridSearchRepository` join `documents` theo thiết kế Pre-filtering).
- **Quy ước nhánh (Branching):**
  - `main`: Luôn ổn định và chạy xanh CI (`./gradlew test` + `npm run build`).
  - Làm từng nhóm/tính năng trên nhánh riêng: `feat/KAN-<id>-<mo-ta-ngan>`, `fix/KAN-<id>-<mo-ta-ngan>`, `chore/KAN-<id>-<mo-ta-ngan>`, rồi merge vào `main` qua Pull Request để GitHub Actions tự kiểm tra.
- **Quy ước Commit (Conventional Commits + Mã Jira — 1 Commit = 1 Đầu việc gọn):**
  - Cú pháp: `<type>(<scope>): <mô tả ngắn gọn> [KAN-xx]`
  - `<type>`: `feat`, `fix`, `test`, `refactor`, `chore`, `docs`.
  - `<scope>`: `repo`, `infra`, `ci`, `db`, `auth`, `audit`, `document`, `idp`, `rag`, `quality`, `billing`, `frontend`, `eval`.
- **Cổng kiểm tra trước khi push (Pre-push Gate):**
  - Tuyệt đối không push `.env`, API key, file tạm Office (`~$*.docx`) hay `*.tsbuildinfo`.
  - Mọi nhánh trước khi push phải vượt qua `./gradlew test` (Backend) và `npm run build` (Frontend).
