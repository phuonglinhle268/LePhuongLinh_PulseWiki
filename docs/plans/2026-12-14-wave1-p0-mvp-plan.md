# Kế hoạch Triển khai Đợt 1 (Wave 1 — P0 Core MVP) — PulseWiki AI

> **Dành cho quy trình Agentic SDLC:** Áp dụng chặt chu trình `Spec-driven → TDD (Red/Green/Refactor) → Review & Refactor → Harness Verify → Commit` cho từng Task theo đúng thứ tự từ **Task 1** đến **Task 12**. Không chia theo ngày; chỉ chuyển sang Task kế tiếp sau khi Task hiện tại vượt qua bộ kiểm thử & bước Review.

**Goal:** Xây dựng hoàn chỉnh bản **P0 Core MVP** chạy end-to-end của **PulseWiki AI** (Multi-tenant Wiki + Light DMS với đánh dấu phiên bản `CURRENT/SUPERSEDED`, Hybrid RAG lọc quyền trong SQL `WHERE`, Pre-LLM PII cục bộ, Khung kiểm duyệt Auto-Triage 3 mức, `Change Proposal`, Health Dashboard & Quota gói cơ bản).

**Architecture:** Modular Monolith bằng **Java 21 + Spring Boot 3** (6 package nghiệp vụ độc lập: `auth`, `document`, `idp`, `rag`, `quality`, `audit` + module `billing` mock P0) kết nối **1 cơ sở dữ liệu duy nhất PostgreSQL 16 (`pgvector` + Full-Text)** và giao diện SPA **ReactJS (Vite + TypeScript + Tailwind CSS)**. Mọi lời gọi AI API (`Gemini API` + `Cohere Rerank`) được tách khỏi DB Transaction (`PENDING → INDEXED / FAILED`) và bảo vệ bởi bộ lọc PII cục bộ trước khi gửi dữ liệu ra ngoài.

**Tech Stack:** Java 21, Spring Boot 3, Spring Security (JWT), Spring Data JPA, Flyway, PostgreSQL 16 + `pgvector`, JUnit 5 + Testcontainers, Apache Tika / PDFBox, Gemini API, Cohere Rerank, ReactJS (Vite, TypeScript, Tailwind CSS, DOMPurify), Docker Compose, GitHub Actions.

**Spec:** [SRS-PulseWiki-AI.md](file:///C:/Users/plinh/.gemini/antigravity/scratch/living-wiki-ai/docs/SRS-PulseWiki-AI.md) (`v3.0`)

---

## Global Constraints (Áp dụng cho mọi Task)
- **Cô lập đa tổ chức:** Luôn lấy `org_id` và `actor_id` từ `SecurityContext` (JWT đã kiểm tra `token_version`); cấm đọc `org_id` từ request body/params.
- **Pre-filtering bắt buộc:** Mọi truy vấn RAG (`FTS` và `pgvector`) bắt buộc lọc `org_id`, quyền đọc, `deleted_at IS NULL`, `ai_indexable = true`, `version_status = 'CURRENT'` và ngày hiệu lực ngay trong câu SQL `WHERE`.
- **Pre-LLM PII Protection:** Quét & che mờ PII cục bộ tại Java Backend **trước khi** gọi bất kỳ API AI bên ngoài nào; không ghi nội dung tài liệu hay chuỗi PII vào log hoặc `audit_logs`.
- **Không giữ DB Transaction khi gọi HTTP AI:** Tách `TX1` (lưu DB + `index_status = PENDING`) và `TX2` (ghi chunks + `index_status = INDEXED / FAILED`).
- **Bảo toàn phiên bản cũ:** Khi upload/cập nhật tài liệu, tuyệt đối không xóa phiên bản cũ (`SUPERSEDED`); chỉ đưa phiên bản `CURRENT` vào chỉ mục RAG.
- **UI Palette:** Clean White `#FFFFFF`, Sidebar `#F8F8F7`, Primary Fresh Terracotta `#C85A3F`, AI Accent Clean Teal `#2B7A78`, Font `Be Vietnam Pro`.

## Review Focus (5 rủi ro dễ lọt nhất cần ghim bằng Test)
1. **Rò rỉ quyền chéo trên RAG / IDOR:** User phòng ban A hoặc công ty A thử đọc/hỏi RAG tài liệu `DEPARTMENT`/`RESTRICTED` của phòng ban B hoặc gửi kèm `org_id` giả → *ghim ở Task 3 & Task 7*.
2. **Lọt bản cũ (`SUPERSEDED`) hoặc tài liệu cấm AI (`ai_indexable = false`) vào RAG:** Sau khi upload `v2.0` hoặc tắt `ai_indexable`, câu hỏi RAG không được phép trích xuất bất kỳ đoạn nào từ `v1.0` hay tài liệu cấm AI → *ghim ở Task 5 & Task 7*.
3. **Lọt PII sang Cloud AI hoặc ra đầu ra LLM:** Upload file chứa CCCD/bảng lương ở chế độ `BLOCK` / `RESTRICTED_NO_AI` / `MASK_BEFORE_AI` phải chặn hoặc che mờ trước khi gọi Gemini API (xác minh bằng Mock HTTP Client) → *ghim ở Task 4 & Task 6*.
4. **Xung đột đồng thời & duyệt Proposal nền cũ:** 2 người sửa cùng trang (`lock_version`) hoặc duyệt Proposal có `base_version_id != current_version_id` phải trả `409 Conflict` và đánh dấu `STALE` → *ghim ở Task 5 & Task 9*.
5. **Suy giảm êm khi AI API lỗi/hết quota:** Ngắt giả lập Gemini/Rerank API → lưu tài liệu không bị mất (`index_status = FAILED` + Retry) và tìm kiếm tự fallback sang Keyword FTS có lọc quyền → *ghim ở Task 6 & Task 7*.

---

## Danh sách Công việc theo Thứ tự Thực hiện (Đợt 1 — 12 Tasks)

### Task 1: Khởi tạo Monorepo, Context cho Agent (`AGENTS.md`), Docker Local & CI cơ bản
**Phạm vi:** Nền tảng dự án cho quy trình `Spec-driven` & `Plan → Code → Review → Test → Deploy`.
**Files:**
- Create: `AGENTS.md`, `docker-compose.yml`, `.github/workflows/ci.yml`
- Create: `backend/` (Spring Boot 3 + Maven, 6 package khung `auth`, `document`, `idp`, `rag`, `quality`, `audit`, `billing`)
- Create: `frontend/` (ReactJS + Vite + TypeScript + Tailwind CSS, cấu hình theme Fresh Terracotta `#C85A3F` & font `Be Vietnam Pro`)

**Interfaces:**
- Produces: Môi trường chạy local (`PostgreSQL 16 + pgvector` trên port `5432`, Backend `:8080`, Frontend `:5173`) + pipeline CI tự động chạy `mvn test` và `npm run build`.

- [ ] **Step 1:** Viết `AGENTS.md` quy định kiến trúc Modular Monolith, quy tắc bảo mật `BR-SEC-01`, chuẩn code Java/React và lệnh chạy Test Harness làm Context cố định cho Agent.
- [ ] **Step 2:** Khởi tạo `docker-compose.yml` dùng image `pgvector/pgvector:pg16`, dự án `backend/` (Java 21, Spring Boot 3, JPA, Security, Flyway, Testcontainers) và `frontend/` (Vite + TS + Tailwind).
- [ ] **Step 3:** Tạo endpoint `GET /api/v1/health` (kiểm tra kết nối PostgreSQL + extension `vector`) và viết test smoke kiểm chứng.
- [ ] **Step 4:** Thiết lập `.github/workflows/ci.yml` tự chạy `mvn test` và `npm run build` khi push/PR.
- [ ] **Step 5:** Xác minh local (`docker compose up -d`, `mvn test`, `npm run build` đều PASS), Review cấu trúc và Commit.

---

### Task 2: Thiết kế Schema Database (Flyway Migrations) & Bộ Dữ liệu Mẫu Tiếng Việt
**Phạm vi:** Toàn bộ bảng P0 trong ERD v3.0 + Indexes tối ưu + Seed Data chân thực phục vụ demo và Test Harness.
**Files:**
- Create: `backend/src/main/resources/db/migration/V1__init_schema.sql`
- Create: `backend/src/main/resources/db/migration/V2__indexes_and_fts.sql`
- Create: `backend/src/main/resources/db/migration/V3__seed_plans_and_demo_orgs.sql`
- Test: `backend/src/test/java/com/pulsewiki/MigrationIntegrationTest.java`

**Interfaces:**
- Consumes: PostgreSQL `pgvector` từ Task 1.
- Produces: Schema 13 bảng P0 (`plans`, `subscriptions`, `organizations`, `departments`, `users`, `user_departments`, `documents`, `document_versions`, `document_chunks`, `change_proposals`, `knowledge_gaps`, `notifications`, `audit_logs`), chỉ mục `HNSW`, `GIN`, `idx_docs_rag_filter`, và 2 công ty demo (`Công ty Alpha Tech` & `Công ty Beta Corp`) kèm 3 gói mock (`FREE`, `PRO`, `BUSINESS`).

- [ ] **Step 1 (TDD):** Viết `MigrationIntegrationTest` (dùng Testcontainers `pgvector/pgvector:pg16`) kiểm tra Flyway chạy sạch, tồn tại extension `vector`, các chỉ mục `HNSW`/`GIN` và dữ liệu seed 3 gói `FREE/PRO/BUSINESS`.
- [ ] **Step 2:** Viết `V1__init_schema.sql` đầy đủ khóa chính, khóa ngoại, cột `version_label`, `version_status`, `triage_level`, `quality_scorecard_jsonb`, `ai_indexable`, `index_status`, `lock_version`, `token_version`, `max_storage_gb`.
- [ ] **Step 3:** Viết `V2__indexes_and_fts.sql` tạo index `HNSW`, `GIN`, B-Tree lọc quyền RAG và unique constraint cần thiết.
- [ ] **Step 4:** Viết `V3__seed_plans_and_demo_orgs.sql` nạp 3 gói chuẩn (`10 GB / 500 GB / 2 TB`), 2 công ty mẫu, phòng ban (*Nhân sự, Tài chính, Sản phẩm*), 4 tài khoản mẫu theo từng vai trò và bộ tài liệu tiếng Việt mẫu (cài sẵn quy trình hoàn ứng, nội quy, kịch bản mâu thuẫn & file PII mẫu để test).
- [ ] **Step 5:** Chạy `mvn test -Dtest=MigrationIntegrationTest` xác minh PASS, Review schema đối chiếu ERD SRS v3.0 và Commit.

---

### Task 3: Xác thực JWT, Thu hồi Quyền Tức thì & Quản trị Tổ chức/Phòng ban/User (`M1 P0`)
**Phạm vi:** `UC-00` (đăng ký Workspace cơ bản), `UC-01`, `UC-03` (phần P0: phòng ban cố định, tạo/phân vai user), `UC-04`.
**Files:**
- Create: `backend/src/main/java/com/pulsewiki/auth/...` (`JwtService`, `JwtAuthFilter`, `AuthController`, `OrgAdminController`, `OrgService`, `UserPrincipal`)
- Test: `backend/src/test/java/com/pulsewiki/auth/AuthAndTenantSecurityTest.java`

**Interfaces:**
- Consumes: Bảng `organizations`, `departments`, `users`, `user_departments`, `subscriptions` từ Task 2.
- Produces: `UserPrincipal(userId, orgId, role, departmentIds, tokenVersion)` trong `SecurityContext`; API `/api/v1/auth/*` và `/api/v1/orgs/*`.

- [ ] **Step 1 (TDD):** Viết `AuthAndTenantSecurityTest` bao phủ: đăng ký Workspace mới nhận gói `FREE` + vai trò `Company Admin`, đăng nhập sai 5 lần bị khóa 15 phút, đổi mật khẩu / đổi vai trò làm `token_version` tăng và JWT cũ nhận `401` ngay lập tức (`AT-04`), gửi `org_id` công ty khác bị từ chối (`AT-01`), và chặn xóa phòng ban khi còn tài liệu hoạt động.
- [ ] **Step 2:** Chạy test xác nhận FAIL (Red).
- [ ] **Step 3:** Cài đặt `JwtService`, `JwtAuthFilter` (xác thực `token_version` & `org.status`), `AuthController` (`register-workspace`, `login`, `refresh`, `change-password`) và `OrgAdminController` (CRUD phòng ban cố định, tạo/sửa vai trò/phòng ban user, cấu hình `pii_policy` & `review_cycle_days`).
- [ ] **Step 4:** Chạy `mvn test -Dtest=AuthAndTenantSecurityTest` xác minh PASS (Green).
- [ ] **Step 5:** Review lỗ hổng IDOR/Privilege Escalation, Refactor và Commit.

---

### Task 4: Bộ Quét & Che mờ PII Cục bộ (`Pre-LLM`) + Nhật ký Kiểm toán (`M7 P0`)
**Phạm vi:** `UC-20` (quét & xử lý PII/bảng lương cục bộ trước khi gửi AI) và `UC-21` (ghi & tra cứu `audit_logs` bất biến).
**Files:**
- Create: `backend/src/main/java/com/pulsewiki/audit/...` (`AuditService`, `AuditController`, `PiiScannerService`, `PiiScanResult`)
- Test: `backend/src/test/java/com/pulsewiki/audit/PiiScannerAndAuditTest.java`

**Interfaces:**
- Consumes: `UserPrincipal` (Task 3), `organizations.settings_jsonb` (`pii_policy`), bảng `audit_logs`.
- Produces: `PiiScannerService.scanAndProcess(text, policy) -> PiiScanResult(hasPii, flags, maskedText, blocked, forceRestrictedNoAi)`; `AuditService.log(action, targetType, targetId, safeMetadata)`.

- [ ] **Step 1 (TDD):** Viết `PiiScannerAndAuditTest` kiểm tra nhận diện CCCD 12 số, CMND 9 số, SĐT VN, STK ngân hàng, cấu trúc bảng lương cá nhân; kiểm tra đủ 3 chính sách `BLOCK`, `MASK_BEFORE_AI` (thay bằng `[REDACTED_*]`), `RESTRICTED_NO_AI` (`AT-03`); và xác minh `AuditService` chỉ ghi loại PII, tuyệt đối không lưu chuỗi nhạy cảm thô (`AT-10`).
- [ ] **Step 2:** Chạy test xác nhận FAIL.
- [ ] **Step 3:** Cài đặt `PiiScannerService` (Regex VN + rule bảng lương + Output Filter dùng lại cho RAG) và `AuditService` + `GET /api/v1/audit-logs` (lọc theo thời gian, actor, action, phân quyền `Company Admin` toàn Org / `Doc Owner` phòng ban).
- [ ] **Step 4:** Chạy test xác minh PASS, Review không để lọt PII ra `SLF4J` log, Refactor và Commit.

---

### Task 5: Lõi Wiki, Mức Bảo mật & Đánh dấu Phiên bản `CURRENT / SUPERSEDED` (`M2 P0`)
**Phạm vi:** `UC-05` (P0), `UC-06`, `UC-07` (đánh dấu phiên bản `v1.0 → v2.0`, giữ bản cũ không xóa, Rollback), `UC-08`.
**Files:**
- Create: `backend/src/main/java/com/pulsewiki/document/...` (`DocumentController`, `DocumentService`, `DocumentVersionService`, `FileStorageService`, `LocalFileStorageService`)
- Test: `backend/src/test/java/com/pulsewiki/document/DocumentLifecycleAndVersionTest.java`

**Interfaces:**
- Consumes: `UserPrincipal` (Task 3), `PiiScannerService` & `AuditService` (Task 4).
- Produces: API `/api/v1/documents/**` (CRUD, `verify`, `versions`, `upload-new-version`, `rollback`, `archive`, `soft-delete`, `flag`, `download`); sự kiện nội bộ `DocumentPublishedEvent` để kích hoạt indexing.

- [ ] **Step 1 (TDD):** Viết `DocumentLifecycleAndVersionTest` kiểm tra: tạo/sửa Wiki có `lock_version` (2 request sửa cùng lúc → trả `409 Conflict`), tải lên/cập nhật phiên bản mới tạo `v2.0 (CURRENT)` và chuyển `v1.0` thành `SUPERSEDED` mà **không xóa bản cũ** (`AT-13`), khôi phục `v1.0` tạo `v3.0`, lọc quyền đọc 3 mức `PUBLIC_ORG / DEPARTMENT / RESTRICTED`, và Soft Delete / tắt `ai_indexable` xóa sạch ngay `document_chunks`.
- [ ] **Step 2:** Chạy test xác nhận FAIL.
- [ ] **Step 3:** Cài đặt `DocumentService`, `DocumentVersionService`, `FileStorageService` (lưu UUID key chống Path Traversal, trả stream/URL có kiểm tra quyền) và `DocumentController`.
- [ ] **Step 4:** Chạy test xác minh PASS, Review tính nhất quán trạng thái phiên bản, Refactor và Commit.

---

### Task 6: Pipeline Chunking/Embedding Bất đồng bộ & Smart Upload IDP (`M3 P0`)
**Phạm vi:** `UC-09`, `UC-10` (phát hiện tài liệu cũ kèm link kiểm tra + 2 lựa chọn cập nhật `v2.0` / tạo mới), `UC-11` (tách TX1/TX2 + `Retry Index`).
**Files:**
- Create: `backend/src/main/java/com/pulsewiki/idp/...` (`IdpController`, `IdpService`, `TextExtractorService`, `ChunkingService`, `IndexingService`, `GeminiClient`)
- Test: `backend/src/test/java/com/pulsewiki/idp/IdpAndIndexingTest.java`

**Interfaces:**
- Consumes: `DocumentService`, `FileStorageService` (Task 5), `PiiScannerService` (Task 4).
- Produces: `POST /api/v1/idp/analyze`, `POST /api/v1/idp/commit`, `POST /api/v1/documents/{id}/retry-index`; `GeminiClient` (OCR/LLM/Embedding dùng chung cho Task 7–9).

- [ ] **Step 1 (TDD):** Viết `IdpAndIndexingTest` (mock `GeminiClient`) kiểm tra: chặn file giả mạo Magic Bytes hoặc `> 10MB`; quét PII cục bộ **xác minh 0 request chứa CCCD gửi tới `GeminiClient`** khi policy là `BLOCK` hoặc `RESTRICTED_NO_AI` (`AT-03`); phát hiện tài liệu cũ trả về `{existingDocId, existingTitle, existingVersionLabel}` để UI hiển thị link + 2 lựa chọn (`AT-13`); khi Embedding API lỗi → tài liệu vẫn lưu thành công với `index_status = FAILED` và `retry-index` khôi phục lên `INDEXED` (`AT-07`).
- [ ] **Step 2:** Chạy test xác nhận FAIL.
- [ ] **Step 3:** Cài đặt `TextExtractorService` (Tika/PDFBox + nhánh Gemini Multimodal OCR tiếng Việt cho ảnh không nhạy cảm), `ChunkingService` (500–800 ký tự, overlap 100, giữ `page_number` & `section_title`), `IndexingService` (tách TX1/TX2, gỡ chunk bản `SUPERSEDED`), và `IdpController`.
- [ ] **Step 4:** Chạy test xác minh PASS, Review rò rỉ file tạm & connection pool, Refactor và Commit.

---

### Task 7: Lõi Hybrid RAG Lọc Quyền Trong SQL + RRF + Rerank + Knowledge Gap (`M4 P0` — Ưu tiên số 1)
**Phạm vi:** `UC-12`, `UC-13` (Pre-filtering cứng trong SQL `WHERE`, Hybrid Search, RRF, Rerank, Anti-Prompt-Injection, Output Guardrail, Fallback Keyword & gom nhóm `Knowledge Gap`).
**Files:**
- Create: `backend/src/main/java/com/pulsewiki/rag/...` (`RagController`, `RagService`, `HybridSearchRepository`, `RerankClient`, `KnowledgeGapService`)
- Test: `backend/src/test/java/com/pulsewiki/rag/RagSecurityAndHybridTest.java`

**Interfaces:**
- Consumes: `GeminiClient` (Task 6), `PiiScannerService` (Task 4), `UserPrincipal` (Task 3), bảng `document_chunks` + `documents` + `knowledge_gaps`.
- Produces: `POST /api/v1/rag/ask` (trả `answer`, `citations[]`, `trustWarnings[]`, `mode: HYBRID | FALLBACK_FTS`), `GET /api/v1/rag/search`.

- [ ] **Step 1 (TDD — Security Harness trọng yếu):** Viết `RagSecurityAndHybridTest` trên Testcontainers PostgreSQL kiểm chứng:
  - Cô lập chéo công ty (`AT-01`) & lọc quyền phòng ban / `RESTRICTED` / `DRAFT` / `ARCHIVED` / `SUPERSEDED` / `ai_indexable = false` ngay trong SQL (`AT-02`).
  - Tài liệu `effective_date` tương lai hoặc quá `expiry_date` không xuất hiện (`AT-05`).
  - Điểm Rerank dưới ngưỡng (`< 0.45`) → từ chối bịa và gom nhóm 2 câu hỏi cùng ý vào 1 `Knowledge Gap` có `frequency = 2` (`AT-09`).
  - Giả lập lỗi Gemini/Rerank → tự động fallback sang Keyword FTS có lọc quyền (`AT-07`).
  - Prompt Injection trong tài liệu + Output PII Guardrail (`AT-08`).
- [ ] **Step 2:** Chạy test xác nhận FAIL.
- [ ] **Step 3:** Cài đặt `HybridSearchRepository` (2 câu Native SQL FTS + `pgvector <=>` dùng chung 1 mảnh `WHERE` phân quyền), thuật toán gộp **RRF (`k=60`)**, `RerankClient`, bọc ngữ cảnh `<document_context>`, `Output Guardrail`, và `KnowledgeGapService`.
- [ ] **Step 4:** Chạy toàn bộ Security RAG Test Harness xác minh PASS 100%, Review kỹ từng mệnh đề SQL `WHERE`, Refactor và Commit.

---

### Task 8: Tóm tắt Tài liệu (Cache) & So sánh 2 Phiên bản `Line + Semantic Diff` (`M5 P0`)
**Phạm vi:** `UC-14` & `UC-15`.
**Files:**
- Create: `backend/src/main/java/com/pulsewiki/document/ReviewAssistService.java` (mở rộng `DocumentController`)
- Test: `backend/src/test/java/com/pulsewiki/document/ReviewAssistTest.java`

**Interfaces:**
- Consumes: `DocumentVersionService` (Task 5), `GeminiClient` (Task 6).
- Produces: `POST /api/v1/documents/{id}/summarize`, `POST /api/v1/documents/{id}/compare`.

- [ ] **Step 1 (TDD):** Viết `ReviewAssistTest` kiểm tra: lần 1 gọi Gemini sinh tóm tắt & lưu cache `ai_summary`, lần 2 trả từ cache không gọi AI; tài liệu `ai_indexable = false` bị từ chối tóm tắt AI nhưng vẫn chạy được **Line-level Diff** cục bộ giữa `v1.0` và `v2.0`.
- [ ] **Step 2:** Chạy test xác nhận FAIL.
- [ ] **Step 3:** Cài đặt `summarize` (có cache + kiểm tra `ai_indexable`) và `compare` (Line-level Diff cục bộ + gọi Gemini giải thích thay đổi có ý nghĩa).
- [ ] **Step 4:** Chạy test PASS, Review & Commit.

---

### Task 9: Khung Tiêu chuẩn Auto-Triage 3 Mức, Phát hiện Mâu thuẫn & Health Dashboard (`M6 P0` — Điểm nhấn)
**Phạm vi:** `UC-16`, `UC-17`, `UC-17B` (Scorecard 5 tiêu chí + `AUTO_APPROVE` / `QUICK_REVIEW` / `STRICT_REVIEW`), `UC-18` (nhắc rà soát & `Verify`), `UC-19`.
**Files:**
- Create: `backend/src/main/java/com/pulsewiki/quality/...` (`AutoTriageService`, `ConflictDetectionService`, `ChangeProposalController`, `ChangeProposalService`, `HealthDashboardController`, `ReviewReminderJob`)
- Test: `backend/src/test/java/com/pulsewiki/quality/QualityAndAutoTriageTest.java`

**Interfaces:**
- Consumes: `DocumentVersionService` (Task 5), `IndexingService` & `GeminiClient` (Task 6), `PiiScannerService` (Task 4).
- Produces: `AutoTriageService.evaluate(version) -> TriageResult(scorecard, triageLevel)`; API `/api/v1/quality/check-impact`, `/api/v1/proposals/**` (`approve`, `batch-approve`, `reject`, `recheck`), `/api/v1/dashboard/health`, `/api/v1/knowledge-gaps/**`, `/api/v1/notifications`.

- [ ] **Step 1 (TDD):** Viết `QualityAndAutoTriageTest` kiểm tra:
  - Sửa lỗi chính tả nhỏ đạt 5/5 tiêu chí trên trang `PUBLIC_ORG` → `AUTO_APPROVE` xuất bản ngay kèm notification FYI + 1-Click Rollback (`AT-14`).
  - Thay đổi con số/điều khoản trọng yếu hoặc phát hiện mâu thuẫn → `STRICT_REVIEW`, tạo `Change Proposal` gắn `base_version_id`, trang gốc chưa bị ghi đè (`AT-06`, `AT-14`).
  - 2 Proposal cùng nhắm `v2`: duyệt Proposal #1 tạo `v3` (`CURRENT`), Proposal #2 tự chuyển `STALE` và trả `409 Conflict` nếu bấm duyệt (`AT-06`).
  - Tạo bài viết từ `Knowledge Gap` và xuất bản → Gap tự chuyển `RESOLVED` (`AT-09`).
- [ ] **Step 2:** Chạy test xác nhận FAIL.
- [ ] **Step 3:** Cài đặt `AutoTriageService` (5 tiêu chí chuẩn + JSON Schema), `ConflictDetectionService`, `ChangeProposalService` (có `lock_version` & `base_version_id`), `HealthDashboardController` và `ReviewReminderJob`.
- [ ] **Step 4:** Chạy test PASS, Review luồng chuyển trạng thái đối chiếu Mục 2.3 SRS, Refactor và Commit.

---

### Task 10: Bộ Kiểm soát Hạn mức Gói Cơ bản (`Quota Guard` & Mock Plan Switching — `M8 P0`)
**Phạm vi:** `UC-22` (P0), `UC-23` (mock), `UC-24` (P0 lõi: kiểm tra trần thành viên, tài liệu, dung lượng GB/TB, lượt AI).
**Files:**
- Create: `backend/src/main/java/com/pulsewiki/billing/...` (`BillingController`, `QuotaGuardService`, `MockPlanService`)
- Test: `backend/src/test/java/com/pulsewiki/billing/QuotaGuardTest.java`

**Interfaces:**
- Consumes: Bảng `plans`, `subscriptions`, `organizations` (Task 2).
- Produces: `QuotaGuardService.assertCanAddMember / assertCanCreateDoc / assertCanConsumeAi(orgId)` tích hợp vào Task 3, 5, 6, 7; API `GET /api/v1/billing/plans`, `GET /api/v1/billing/subscription`, `POST /api/v1/billing/mock-switch`.

- [ ] **Step 1 (TDD):** Viết `QuotaGuardTest` kiểm tra công ty gói `FREE` (5 người, 50 tài liệu, 50 lượt AI) bị chặn `402 Payment Required` khi thêm người thứ 6 hoặc vượt lượt AI; sau khi gọi `mock-switch` sang `PRO` (30 người, `500 GB`, 1.500 lượt AI) thì thao tác thành công ngay (`AT-11`); đồng thời xác minh `Viewer/Editor` không gọi được API chuyển gói (`BR-BILL-01`).
- [ ] **Step 2:** Chạy test xác nhận FAIL.
- [ ] **Step 3:** Cài đặt `QuotaGuardService`, `MockPlanService`, `BillingController` và gắn kiểm tra hạn mức vào các service tương ứng.
- [ ] **Step 4:** Chạy test PASS, Review & Commit.

---

### Task 11: Xây dựng Giao diện ReactJS (App Shell + 7 Màn hình P0)
**Phạm vi:** Toàn bộ Frontend kết nối API thật, đúng hệ màu **Clean White (`#FFFFFF` / `#F8F8F7`) + Fresh Terracotta (`#C85A3F`) + Clean Teal (`#2B7A78`)**, chống Stored XSS (`DOMPurify`).
**Files:**
- Create: `frontend/src/layouts/AppShell.tsx`, `frontend/src/api/client.ts` (JWT + auto-refresh)
- Create: `frontend/src/pages/` (`LoginRegisterPage`, `WikiWorkspacePage`, `AiQaSplitPage`, `SmartUploadIdpPage`, `ProposalsDiffPage`, `HealthDashboardPage`, `OrgAdminPage`)

**Interfaces:**
- Consumes: Toàn bộ REST API P0 từ Task 3–10.
- Produces: Ứng dụng Web SPA hoàn chỉnh chạy được toàn bộ luồng E2E cho 4 vai trò cấp công ty.

- [ ] **Step 1:** Dựng `AppShell` (Header tìm nhanh `Ctrl+K`, Sidebar cây phòng ban, Badge vai trò) + luồng Đăng nhập / Đăng ký Workspace.
- [ ] **Step 2:** Dựng `WikiWorkspacePage`: đọc tài liệu (sanitize XSS), thanh trạng thái sống + cờ `AI Indexed`, Panel phải (*Tóm tắt AI*, *Lịch sử phiên bản `CURRENT/SUPERSEDED`*, *So sánh `v1` vs `v2`*, nút *Tải lên phiên bản mới* & *Báo lỗi*).
- [ ] **Step 3:** Dựng `AiQaSplitPage`: Split-View 55/45 — Trái hiển thị phạm vi quyền, câu trả lời có thẻ trích dẫn `[1]` + nhãn độ tin cậy + thông báo Fallback nếu AI bận; Phải là **Citation Viewer** tự cuộn & highlight đoạn gốc.
- [ ] **Step 4:** Dựng `SmartUploadIdpPage`: 2 cột — hộp khai báo nhạy cảm, form AI tự điền, cảnh báo PII, thông báo **"Tài liệu [Tên — v1.0] (link mở kiểm tra) đã tồn tại trên hệ thống"** kèm 2 nút chọn (*Cập nhật `v2.0`* / *Tạo mới*), và hiển thị **Scorecard 5 tiêu chí**.
- [ ] **Step 5:** Dựng `ProposalsDiffPage` (xem Diff Trước/Sau, Scorecard, `Approve / Edit & Approve / Batch Approve / Reject`, cảnh báo `STALE`), `HealthDashboardPage` (4 thẻ KPI, hàng đợi `Knowledge Gap` → tạo bài mới, `Index Failed` → Retry) và `OrgAdminPage` (Phòng ban, Thành viên, Chính sách PII, Bảng giá mock & Mức sử dụng, Audit Log).
- [ ] **Step 6:** Chạy `npm run build`, kiểm tra responsive & không lỗi console, Review UI/UX và Commit.

---

### Task 12: AI Eval Harness, Review & Refactor Tổng thể, Fixbug & Deployment (`CI/CD`)
**Phạm vi:** Hoàn thiện vòng **`Test (Harness) → Review & Refactor → Fixbug → Deployment`** cho toàn bộ Đợt 1.
**Files:**
- Create: `eval/rag_eval_dataset.json` (15–20 câu hỏi tiếng Việt mẫu gồm câu hỏi có nguồn, câu hỏi ngoài quyền, câu hỏi chưa có tài liệu & câu chứa Prompt Injection)
- Create: `eval/run_eval_harness.py` (tự động chấm tỷ lệ trích dẫn đúng, 0% rò rỉ quyền & độ chuẩn Auto-Triage)
- Create: `backend/Dockerfile`, `.github/workflows/deploy.yml`

**Interfaces:**
- Consumes: Toàn bộ hệ thống Backend + Frontend (Task 1–11).
- Produces: Báo cáo kết quả **Test Harness + AI Eval Harness** và bản chạy Live trên Internet (Frontend Vercel + Backend Docker + PostgreSQL `pgvector`).

- [ ] **Step 1:** Xây dựng và chạy `run_eval_harness.py` trên bộ dữ liệu mẫu tiếng Việt; xác nhận đạt tiêu chí: **0% rò rỉ quyền**, tỷ lệ trích dẫn đúng nguồn `>= 90%`, phát hiện đúng mâu thuẫn & phân loại đúng 3 mức Auto-Triage.
- [ ] **Step 2:** Chạy toàn bộ kịch bản nghiệm thu P0 (`AT-01` → `AT-14` trừ phần `P1` của `AT-12`) trên môi trường tích hợp E2E; ghi nhận và **Fixbug** dứt điểm mọi lỗi phát sinh.
- [ ] **Step 3:** Thực hiện 1 vòng **Review & Refactor** toàn bộ nhánh mã nguồn (dọn code thừa, kiểm tra không lộ secret/API key, chuẩn hóa thông báo lỗi tiếng Việt).
- [ ] **Step 4:** Viết `backend/Dockerfile` và `.github/workflows/deploy.yml` triển khai Backend (Render/Railway/VPS) và Frontend (Vercel); kiểm tra bản Live Demo chạy thông suốt mọi luồng P0.
- [ ] **Step 5:** Gắn tag release `v1.0-mvp-wave1` và hoàn thiện tài liệu hướng dẫn chạy/demo (`README.md`).
