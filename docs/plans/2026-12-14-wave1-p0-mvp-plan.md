# Kế hoạch Triển khai Đợt 1 (Wave 1 — P0 Core MVP — Vertical Slice) — PulseWiki AI

> **Phương pháp triển khai:** **Vertical Slicing (Cắt lát dọc theo luồng nghiệp vụ)** kết hợp chu trình **Agentic SDLC**: `Spec-driven → TDD (Red/Green/Refactor) → Review & Refactor → Harness Verify → Commit`. Sau mỗi Nhóm đều có **Backend + Test Harness + Giao diện ReactJS chạy được đầu-cuối trên trình duyệt** để tự kiểm chứng sớm, tránh dồn tích hợp FE về cuối kỳ.

**Goal:** Xây dựng hoàn chỉnh bản **P0 Core MVP** chạy end-to-end của **PulseWiki AI** (Multi-tenant Wiki + Light DMS với phiên bản `CURRENT/SUPERSEDED`, Hybrid RAG lọc quyền trong SQL `WHERE`, Pre-LLM PII cục bộ, Auto-Triage 3 mức, `Change Proposal`, Health Dashboard & Quota gói cơ bản).

**Architecture & Stack:** Modular Monolith **Java 21 + Spring Boot 3 (Gradle Wrapper)** · Single-Database **PostgreSQL 16 + `pgvector`** · **ReactJS 18 + Vite + TypeScript + Tailwind CSS** (`#FFFFFF` / `#F8F8F7` / `#C85A3F` / `#2B7A78`, font `Be Vietnam Pro`) · **Gemini API + Cohere Rerank** · **Eval Harness (`eval/`)** · **GitHub Actions CI/CD**.

**Tài liệu tham chiếu:**
- Đặc tả nghiệp vụ: [SRS-PulseWiki-AI.md](../specs/SRS-PulseWiki-AI.md) (`v3.0`)
- Kiến trúc & DB: [ARCHITECTURE.md](../ARCHITECTURE.md)
- Hợp đồng API & mã lỗi: [API_CONTRACT.md](../API_CONTRACT.md)
- Quy chuẩn thực thi & UI: [CONVENTIONS.md](../CONVENTIONS.md)
- Tiến độ hiện tại: [CURRENT_STATE.md](../CURRENT_STATE.md)
- Jira Backlog (`53 Tasks` / `94 Subtasks`): `KAN` (`KAN-4` → `KAN-156`)

---

## Global Constraints (Áp dụng cho mọi Nhóm)
- **Cô lập đa tổ chức (`BR-SEC-01`):** Lấy `org_id`, `actor_id` từ `SecurityContext` (JWT đã kiểm tra `token_version` & `org.status`); cấm nhận `org_id` từ client.
- **Pre-filtering trong SQL (`BR-M4-01`):** Mọi truy vấn RAG (`FTS` và `pgvector`) bắt buộc lọc `org_id`, quyền đọc, `deleted_at IS NULL`, `ai_indexable = true`, `version_status = 'CURRENT'` và ngày hiệu lực ngay trong `WHERE`.
- **Pre-LLM PII (`UC-20`):** Quét & che mờ PII/lương cục bộ trước khi gọi AI API; cấm ghi nội dung gốc/PII vào log và `audit_logs`.
- **Tách Transaction khỏi HTTP AI (`BR-CONS-01`):** Tách `TX1` (`index_status = PENDING`) và `TX2` (`INDEXED / FAILED` + `Retry`).
- **Bảo toàn phiên bản (`BR-M2-01`):** Cập nhật/upload lại không xóa bản cũ (`SUPERSEDED`); chỉ bản `CURRENT` vào chỉ mục RAG.

---

## Lộ trình 6 Nhóm Cắt Lát Dọc (Vertical Slices — Đồng bộ 100% Jira `KAN`)

### Nhóm 1 (`KAN-4`): Hạ tầng, Context & Database — **[DONE]** (`01.` → `09.`)
**Đầu ra kiểm chứng:** Monorepo + `AGENTS.md` + 4 file docs chuẩn + `docker-compose.yml` (`pgvector/pgvector:pg16`) + Backend Gradle + Frontend Vite/Tailwind + Flyway `V1..V3` + Testcontainers `pgvector` + CI/CD GitHub Actions xanh 4/4.
- [x] `01. KAN-5` `[DevOps]` Khởi tạo Monorepo & bộ ngữ cảnh `AGENTS.md` / `docs/` bám SRS v3.0
- [x] `02. KAN-6` `[DevOps]` Cấu hình `docker-compose.yml` chạy PostgreSQL 16 + `pgvector`
- [x] `03. KAN-7` `[BE]` Khởi tạo Java 21 + Spring Boot 3 (Gradle) Modular Monolith & `GET /api/v1/health`
- [x] `04. KAN-8` `[FE]` Khởi tạo ReactJS + Vite + TypeScript + Tailwind CSS (Clean White & Fresh Terracotta)
- [x] `05. KAN-9` `[DevOps]` Thiết lập GitHub Actions CI/CD (`.github/workflows/ci.yml`, `deploy.yml`)
- [x] `06. KAN-10` `[DB]` Viết Flyway `V1__init_schema.sql` tạo 13 bảng P0 + `document_acl`
- [x] `07. KAN-11` `[DB]` Viết Flyway `V2__indexes_and_fts.sql` tạo index `HNSW`, `GIN` & Pre-filtering
- [x] `08. KAN-12` `[DB]` Viết Flyway `V3__seed_plans_and_demo_orgs.sql` nạp 3 gói mock & dữ liệu mẫu tiếng Việt
- [x] `09. KAN-13` `[QA]` Viết Contract & Integration Test Flyway + `pgvector` trên Testcontainers

---

### Nhóm 2 (`KAN-14`): Xác thực, Tổ chức, PII, Audit & FE Login/Admin (`M1, M7`) — **[DONE]** (`10.` → `19.`)
**Đầu ra kiểm chứng đầu-cuối:** Đăng ký Workspace mới, đăng nhập JWT thật trên trình duyệt, quản lý Phòng ban cố định / User / Role / Chính sách PII, xem Audit Log, và kiểm chứng tự động chống IDOR (`AT-01`), thu hồi phiên tức thì (`AT-04`), lọc PII sạch (`AT-03`, `AT-10`).
- [x] `10. KAN-15` `[BE]` JWT Auth (`login`, `refresh`, `change-password`), khóa 15p sau 5 lần sai & kiểm tra `token_version`
- [x] `11. KAN-16` `[BE]` API đăng ký Workspace cơ bản (`POST /api/v1/auth/register-workspace`)
- [x] `12. KAN-17` `[BE]` API quản lý Phòng ban cố định, User/Role & chính sách PII/rà soát (`orgs/settings`)
- [x] `13. KAN-18` `[QA]` Test TDD Auth, chống IDOR (`AT-01`) & thu hồi token tức thì (`AT-04`)
- [x] `14. KAN-19` `[BE]` `PiiScannerService` cục bộ Pre-LLM (Regex VN, quy tắc bảng lương & Output Filter)
- [x] `15. KAN-20` `[BE]` `AuditService` bất biến (0 raw PII) & API tra cứu `GET /api/v1/audit-logs`
- [x] `16. KAN-21` `[QA]` Test TDD cho `PiiScannerService` & `AuditService` (`AT-03`, `AT-10`)
- [x] `17. KAN-49` `[FE]` Dựng `AppShell` (Header tìm nhanh `Ctrl+K`, thông báo, Sidebar cây phòng ban) & `api/client.ts`
- [x] `18. KAN-50` `[FE]` Dựng trang Đăng nhập & Đăng ký Workspace
- [x] `19. KAN-56` `[FE]` Dựng trang Quản trị Công ty theo Tab (Phòng ban, User/Role, PII Policy, Audit Log & khung Bảng giá mock)

---

### Nhóm 3 (`KAN-22`): Lõi Wiki, Phiên bản, Smart Upload IDP & FE Workspace (`M2, M3`) — **[DONE]** (`20.` → `31.`)
**Đầu ra kiểm chứng đầu-cuối:** Tạo/sửa trang Wiki trực tiếp trên web (`DOMPurify`, chống ghi đè `lock_version`), tải file thông minh (Magic Bytes, quét PII cục bộ, phát hiện tài liệu cũ kèm link + 2 lựa chọn), nâng phiên bản `v1.0 (SUPERSEDED) → v2.0 (CURRENT)` không xóa bản cũ, tách `TX1/TX2` + `Retry Index`.
- [x] `20. KAN-23` `[BE]` `FileStorageService` (UUID key, chống Path Traversal) & kiểm tra Magic Bytes `<= 10MB`
- [x] `21. KAN-24` `[BE]` CRUD Wiki với Optimistic Locking (`lock_version`), 3 mức bảo mật & cờ `ai_indexable`
- [x] `22. KAN-25` `[BE]` `DocumentVersionService` (`CURRENT / SUPERSEDED`), Rollback, Archive & Soft Delete xóa chunks
- [x] `23. KAN-26` `[BE]` API tải file gốc có kiểm tra quyền & API gắn cờ báo lỗi tài liệu (`flag`)
- [x] `24. KAN-27` `[QA]` Test TDD vòng đời tài liệu, `lock_version` & phiên bản `CURRENT/SUPERSEDED` (`AT-13`)
- [x] `25. KAN-28` `[BE]` `TextExtractorService` (Tika/PDFBox) & `ChunkingService` (overlap + page/section)
- [x] `26. KAN-29` `[AI]` `GeminiClient` (Multimodal OCR tiếng Việt, Metadata JSON & Batch Embedding)
- [x] `27. KAN-30` `[BE]` `POST /api/v1/idp/analyze` (PII Pre-LLM + phát hiện tài liệu cũ kèm link & 2 lựa chọn)
- [x] `28. KAN-31` `[BE]` `POST /api/v1/idp/commit` & `retry-index` (tách `TX1 PENDING` & `TX2 INDEXED/FAILED`)
- [x] `29. KAN-32` `[QA]` Test TDD cho IDP, chặn gửi PII ra `GeminiClient` & phục hồi lỗi Embedding (`AT-03`, `AT-07`, `AT-13`)
- [x] `30. KAN-51` `[FE]` Dựng trang Đọc & Soạn Wiki (`DOMPurify`, phiên bản `CURRENT/SUPERSEDED`, Diff & tải bản mới)
- [x] `31. KAN-53` `[FE]` Dựng trang Smart Upload IDP 2 cột (khai báo nhạy cảm, PII, link tài liệu cũ + 2 lựa chọn & Scorecard)

---

### Nhóm 4 (`KAN-33`): Hybrid RAG, Tóm tắt/So sánh & FE Hỏi đáp AI (`M4, M5`) — **[DONE]** (`32.` → `39.`)
**Đầu ra kiểm chứng đầu-cuối (Core Product Demo):** Hỏi đáp AI tiếng Việt ngay trên Split-View có trích dẫn `[1]..[n]` highlight đoạn gốc, lọc quyền cứng trong SQL `WHERE` (0% rò rỉ), fallback Keyword FTS khi AI lỗi, gom nhóm `Knowledge Gap`, tóm tắt có cache và so sánh 2 phiên bản `v1.0` vs `v2.0`.
- [x] `32. KAN-34` `[BE]` `HybridSearchRepository` (FTS + `pgvector` dùng chung SQL `WHERE` lọc quyền & `CURRENT`)
- [x] `33. KAN-35` `[AI]` Thuật toán gộp RRF (`k=60`), tích hợp Cohere `RerankClient` & ngưỡng tin cậy `0.45`
- [x] `34. KAN-36` `[AI]` `RagService` (`<document_context>` chống Prompt Injection, trích dẫn, Output Guardrail & Fallback FTS)
- [x] `35. KAN-37` `[BE]` `KnowledgeGapService` gom nhóm câu hỏi tương tự bằng `pgvector` (`>= 0.85`)
- [x] `36. KAN-38` `[QA]` Security RAG Test Harness (`AT-01`, `AT-02`, `AT-05`, `AT-07`, `AT-08`, `AT-09`)
- [x] `37. KAN-39` `[AI]` API tóm tắt tài liệu `summarize` (cache `ai_summary`, khóa khi `ai_indexable=false`)
- [x] `38. KAN-40` `[BE]` API `compare` so sánh 2 phiên bản (Line-level Diff cục bộ + Semantic Diff AI)
- [x] `39. KAN-52` `[FE]` Dựng trang Hỏi đáp AI Split-View (Chat trích dẫn + Citation Viewer highlight đoạn gốc)

---

### Nhóm 5 (`KAN-48`): Auto-Triage, Change Proposal, Quota Mock & FE Dashboard (`M6, M8`) — **[DONE]** (`40.` → `48.`)
**Đầu ra kiểm chứng đầu-cuối:** Điểm nhấn quản trị chất lượng tri thức — chấm Scorecard 5 tiêu chí + phân luồng duyệt 3 mức (`AUTO_APPROVE / QUICK_REVIEW / STRICT_REVIEW`), phát hiện mâu thuẫn sinh `Change Proposal` chống nền cũ `STALE`, Health Dashboard (KPI + Knowledge Gaps + Retry Index), và Quota Guard cho 3 gói `FREE / PRO / BUSINESS` (nối hoàn thiện tab Bảng giá trong Admin).
- [x] `40. KAN-41` `[AI]` `AutoTriageService` chấm Scorecard 5 tiêu chí & phân luồng 3 mức duyệt
- [x] `41. KAN-42` `[AI]` `ConflictDetectionService` (`check-impact`) phát hiện mâu thuẫn & sinh `Change Proposal`
- [x] `42. KAN-43` `[BE]` API duyệt Proposal (`approve`, `batch-approve`, `reject`, `recheck`) chống duyệt nền cũ `STALE`
- [x] `43. KAN-44` `[BE]` `ReviewReminderJob`, API `verify`, `HealthDashboardController` & `notifications/gaps`
- [x] `44. KAN-45` `[QA]` Test TDD cho Auto-Triage 3 mức & duyệt Proposal đồng thời/nền cũ (`AT-06`, `AT-14`)
- [x] `45. KAN-46` `[BE]` `QuotaGuardService` & API gói cước mock (`FREE / PRO / BUSINESS` theo GB/TB)
- [x] `46. KAN-47` `[QA]` Test TDD kiểm tra chặn vượt trần gói & phân quyền chuyển gói (`AT-11`)
- [x] `47. KAN-54` `[FE]` Dựng trang Duyệt Change Proposal & Auto-Triage (Diff Trước/Sau, Batch Approve, `STALE`, 1-Click Rollback)
- [x] `48. KAN-55` `[FE]` Dựng trang Health Dashboard (4 thẻ KPI, hàng đợi Knowledge Gap & Index Failed Retry)

---

### Nhóm 6 (`KAN-57`): AI Eval Harness, Review, Fixbug & Deployment (`49.` → `53.`) — **[PHẦN TÍNH NĂNG DONE — 3 TASK RELEASE DỜI SANG CUỐI WAVE 2]**
**Ghi chú:** `49. KAN-58` và `50. KAN-59` đã hoàn tất trên `main`. Ba task đóng gói/phát hành cuối (`KAN-60 → KAN-62`) được dời sang **Chặng Release Cuối (`11/01 → 13/01/2027`)** ngay sau khi hoàn tất [Wave 2 Plan](2026-12-29-wave2-p1-completion-plan.md).
- [x] `49. KAN-58` `[AI]` Hoàn thiện bộ `eval/rag_eval_dataset.json` (15–20 câu tiếng Việt) & chạy `eval/run_eval_harness.py` trên API thật
- [x] `50. KAN-59` `[QA]` Chạy kiểm thử E2E toàn bộ kịch bản P0 (`AT-01` → `AT-14`) & Fixbug
- [ ] `51. KAN-60` `[BE][FE]` Review & Refactor tổng thể codebase (bảo mật, log sạch PII, tối ưu) *(Dời sang Release Cuối sau Wave 2)*
- [ ] `52. KAN-61` `[DevOps]` Hoàn thiện `backend/Dockerfile` & `.github/workflows/deploy.yml` triển khai Live *(Dời sang Release Cuối sau Wave 2)*
- [ ] `53. KAN-62` `[DevOps]` Kiểm thử bản Live Demo & hoàn thiện `README.md` hướng dẫn chạy/demo *(Dời sang Release Cuối sau Wave 2)*
