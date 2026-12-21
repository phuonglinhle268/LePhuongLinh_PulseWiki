# Trạng thái Hiện tại & Bàn giao Phiên (Current State / Handoff)

> **Cập nhật lần cuối:** `2026-12-21` · **Nhánh hiện tại:** `feat/KAN-48-triage-proposal-quota` (từ `main` `c683ccc`) · **CI/CD (`main`):** Xanh 100% (Nhóm 4 `KAN-33` đã merge vào `main`)
> *File duy nhất cần đọc kèm [AGENTS.md](../AGENTS.md) khi bắt đầu phiên mới hoặc chuyển giao sang Agent khác.*

---

## 1. Tiến độ theo Lộ trình Cắt Lát Dọc (Vertical Slice — Đợt 1 `P0 Core MVP`)

- **Jira Project:** `KAN` (`PulseWiki` — `https://phuonglinhle.atlassian.net/jira/software/projects/KAN`)
- **GitHub Repo:** `https://github.com/phuonglinhle268/LePhuongLinh_PulseWiki`
- **Chiến lược triển khai:** Mỗi nhóm kết hợp **BE + QA + FE** (Vertical Slice) để test đầu-cuối trực tiếp trên trình duyệt ngay khi xong từng chặng.

| Nhóm / Epic | Jira (Thứ tự `01.` → `53.`) | Trạng thái | Đầu ra chạy được cuối chặng |
|---|---|---|---|
| **Nhóm 1: Hạ tầng, Context & Database** | `KAN-4` (`01. KAN-5` → `09. KAN-13`) | **DONE** | Backend Gradle + Flyway `V1..V3` + Testcontainers `pgvector`, Frontend Vite/Tailwind, Eval Harness, CI/CD xanh 4/4 |
| **Nhóm 2: Auth, Tổ chức, PII, Audit & FE Login/Admin** | `KAN-14` (`10. KAN-15` → `19. KAN-56`) | **DONE (`main`)** | Đăng ký/đăng nhập JWT trên web, quản trị Phòng ban/User/PII/Audit Log + test `AT-01/03/04/10` |
| **Nhóm 3: Lõi Wiki, Phiên bản, Smart Upload IDP & FE Workspace** | `KAN-22` (`20. KAN-23` → `31. KAN-53`) | **DONE (`main`)** | Đọc/soạn Wiki, upload IDP phát hiện tài liệu cũ + 2 lựa chọn, `v1.0/v2.0` trên web + test `AT-03/07/13` |
| **Nhóm 4: Hybrid RAG, Tóm tắt/So sánh & FE Hỏi đáp AI** | `KAN-33` (`32. KAN-34` → `39. KAN-52`) | **DONE (`main`)** | **Core Product Demo:** Hỏi đáp AI Split-View có citation `[1]..[n]`, tóm tắt & diff 2 phiên bản + Security RAG Harness |
| **Nhóm 5: Auto-Triage, Change Proposal, Quota Mock & FE Dashboard** | `KAN-48` (`40. KAN-41` → `48. KAN-55`) | **In Progress** | Scorecard 5 tiêu chí, duyệt Diff Proposal / `STALE`, Health Dashboard & Quota gói mock + test `AT-06/11/14` |
| **Nhóm 6: AI Eval Harness, Review, Fixbug & Deployment** | `KAN-57` (`49. KAN-58` → `53. KAN-62`) | Pending | Eval dataset thật, E2E `AT-01..14`, Refactor & Live Demo |

---

## 2. Trạng thái Code, Hạ tầng & Kiểm chứng Mới nhất

- **Backend (`backend/`):**
  - Java 21 (`--release 21`) + Spring Boot `3.4.5` + Gradle Wrapper `9.9.4`.
  - Flyway migrations đã kiểm chứng thật trên `pgvector/pgvector:pg16`:
    - `V1__init_schema.sql`: 13 bảng P0 + `document_acl`, extensions `pgcrypto`, `vector`, `pg_trgm`.
    - `V2__indexes_and_fts.sql`: `HNSW`, `GIN ('simple')`, `idx_docs_rag_filter`, `idx_versions_hash`.
    - `V3__seed_plans_and_demo_orgs.sql`: 3 gói (`FREE 10GB`, `PRO 500GB`, `BUSINESS 2TB`), 2 org tách biệt (`alpha-tech`, `beta-corp`), 5 user demo (mật khẩu dev `PulseWiki@2026`), bộ tài liệu mẫu gồm `v1.0 SUPERSEDED` + `v2.0 CURRENT` và 1 tài liệu `RESTRICTED` (`ai_indexable = false`).
    - `V4__fix_demo_user_passwords.sql`: sửa hash BCrypt(10) của 5 user demo từ `V3` khớp thật với `PulseWiki@2026` bằng `pgcrypto`.
  - Test hiện có (đều PASS trên Testcontainers `1.21.4` & JDK 21/24/26):
    - **Nhóm 1 & 2:** `JwtServiceTest` (7), `JwtAuthFilterTest` (7), `AuthServiceTest` (11), `WorkspaceRegistrationServiceTest` (5), `OrgAdminServicesTest` (8), `PiiScannerServiceTest` (8), `AuditServiceTest` (3), `AuthIntegrationTest` (7), `RegisterWorkspaceIntegrationTest` (5), `OrgAdminIntegrationTest` (4), `At01MultiTenantIdorIntegrationTest` (4), `At04TokenRevocationAndOffboardingIntegrationTest` (5), `PiiScannerControllerIntegrationTest` (2), `AuditLogIntegrationTest` (3), `At03PreLlmPiiDefenseIntegrationTest` (4), `At10ImmutableAuditTrailIntegrationTest` (2), `HealthControllerTest` (1), `FlywayMigrationContractTest` (3), `MigrationIntegrationTest` (1).
    - **Nhóm 3:** `FileValidationServiceTest` (9), `FileStorageServiceTest` (3), `DocumentCrudIntegrationTest`, `DocumentLifecycleIntegrationTest`, `DocumentFileAndFlagIntegrationTest`, `At13DocumentLifecycleAndVersioningIntegrationTest`, `TextExtractorServiceTest` (6), `ChunkingServiceTest` (3), `GeminiClientTest` (5), `IdpAnalyzeIntegrationTest` (3), `IdpCommitServiceTest` (4), `IdpCommitIntegrationTest` (3), `At07IdpSecurityAndResilienceIntegrationTest` (3).
    - **Nhóm 4:** `HybridSearchRepositoryTest` (4), `HybridSearchRepositoryIntegrationTest` (4), `RrfFusionServiceTest` (2), `RerankClientTest` (3), `RagServiceTest` (4), `RagControllerTest` (2), `KnowledgeGapServiceTest` (2), `KnowledgeGapRepositoryIntegrationTest` (1), `SecurityRagAcceptanceIntegrationTest` (6 — `AT-01/02/05/07/08/09`), `DocumentSummaryServiceTest` (4), `DocumentCompareServiceTest` (4), `DocumentAiAssistantControllerTest` (2).
- **Frontend (`frontend/`):** ReactJS 18 + Vite 6 + TypeScript + Tailwind CSS (Fresh Warm Editorial). Đã hoàn thiện cấu trúc phân tầng (`api/`, `types/`, `hooks/`, `utils/`, `layouts/`, `components/common/`, `pages/{auth,dashboard,admin,documents,rag}/`) cho Nhóm 2 (`KAN-49/50/56`), Nhóm 3 (`KAN-51/53`) & Nhóm 4 (`KAN-52`): `api/client.ts` (JWT Bearer + auto-refresh single-flight + FormData + Blob download), `AppShell`, Đăng nhập / Đăng ký Workspace / Đổi mật khẩu, Trang Quản trị Công ty 5 Tab, Kho Wiki (`/documents`), Đọc/Soạn Split-View `DOMPurify` + Lịch sử phiên bản + Diff + nút quay lại Hỏi đáp AI (`/documents/:id`), Smart Upload IDP 2 cột (`/idp/upload`), và Trang Hỏi đáp AI Split-View (`/rag`: Chat trích dẫn `[1]..[n]`, Citation Viewer highlight đoạn gốc, Tóm tắt AI, lưu lịch sử phiên chat theo user). `npm run build` (`tsc -b && vite build`) PASS.
- **Eval (`eval/`):** `rag_eval_dataset.json` + `run_eval_harness.py` (`--dry-run` PASS).
- **CI/CD (`.github/workflows/`):**
  - `CI — Build & Test Harness` (`ci.yml`): Backend + Frontend + Eval **PASS** (0 warning, `actions/checkout@v7`, `setup-java@v6`, `setup-node@v7`, `setup-python@v7`).
  - `CD — Deploy PulseWiki AI` (`deploy.yml`): Build Backend Docker Image **PASS**.

---

## 3. Lưu ý Môi trường & Quyết định Kỹ thuật Đã chốt

- **Múi giờ PostgreSQL 16 Docker:** Khóa `-Duser.timezone=Asia/Ho_Chi_Minh` trong `PulseWikiApplication.java` và `backend/build.gradle`.
- **Docker Engine 29.x + Testcontainers:** Giữ `testcontainers.version = '1.21.4'` trong `backend/build.gradle`.
- **Gradle Wrapper trong Git:** Giữ ngoại lệ `!backend/gradle/wrapper/gradle-wrapper.jar` trong `.gitignore` và `eol=lf` cho `backend/gradlew` trong `.gitattributes`.
- **Windows PowerShell:** Tránh tạo UTF-8 BOM khi viết file Java/SQL.
- **Giao diện Stitch:** 6 file HTML tại `docs/design/stitch/` là khung thẩm mỹ tham khảo; nội dung & luồng thực tế bám SRS `v3.0`.

---

## 4. Việc cần làm Ngay khi Mở Phiên Mới (Next Steps)

Triển khai **Nhóm 3 (`KAN-22`: `20. KAN-23` → `31. KAN-53`)** trên nhánh `feat/KAN-22-wiki-idp`:
1. ~~`20. KAN-23` `[BE]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** `StorageProperties`, `AllowedFileType`, `FileValidationService` (Magic Bytes PDF/DOCX-OOXML/PNG/JPG/TXT/MD, giới hạn `<= 10MB`, SHA-256), `FileStorageService` (UUID key `<orgId>/<uuid>.<ext>`, chống Path Traversal 2 lớp) & `MaxUploadSizeExceededException` (`413 FILE_TOO_LARGE`) + 12 unit tests (`FileValidationServiceTest`, `FileStorageServiceTest`).
2. ~~`21. KAN-24` `[BE]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** CRUD Wiki (`DocumentController` `/api/v1/documents/**`, `DocumentService`, `DocumentAccessService`, `DocumentEntity` `@Version lock_version`, `DocumentVersionEntity`, `DocumentAclEntity`): phân quyền 3 mức (`PUBLIC_ORG / DEPARTMENT / RESTRICTED` + `document_acl`), chống ghi đè `409 DOC_LOCK_CONFLICT`, kiểm tra hạn mức gói, tích hợp Pre-LLM `PiiScannerService` & `AuditEventService` + `DocumentCrudIntegrationTest`.
3. ~~`22. KAN-25` `[BE]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** `DocumentVersionService` & `DocumentLifecycleController` (`/versions`, `/verify`, `/rollback`, `/archive`, `/restore`, `DELETE`), `DocumentChunkCleanupRepository` xóa sạch `document_chunks` khi Archive / Soft Delete + `DocumentLifecycleIntegrationTest`.
4. ~~`23. KAN-26` `[BE]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** `DocumentFileAndFlagService` & `DocumentFileAndFlagController` (`GET /api/v1/documents/{id}/file`, `GET /api/v1/documents/{id}/versions/{versionId}/file` hỗ trợ cả `SUPERSEDED`, `POST /api/v1/documents/{id}/flag` chuyển `NEEDS_REVIEW` + tạo `notifications` cho Owner + ghi `Audit Log`), xử lý `NoResourceFoundException` → `404` + `DocumentFileAndFlagIntegrationTest`.
5. ~~`24. KAN-27` `[QA]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** Bộ kiểm thử nghiệm thu [At13DocumentLifecycleAndVersioningIntegrationTest](backend/src/test/java/com/pulsewiki/document/integration/At13DocumentLifecycleAndVersioningIntegrationTest.java) (`AT-13`: nâng cấp `v1.0 SUPERSEDED → v2.0 CURRENT` giữ nguyên cả 2 file gốc, lưu nháp `v3.0 DRAFT` không ghi đè `CURRENT` tới khi `/verify`, chống `409 DOC_LOCK_CONFLICT` trên cả `PUT` & `POST /versions`, ACL phòng ban, cô lập đa tenant `404` và bảo toàn `document_versions` khi xóa mềm).
6. ~~`25. KAN-28` `[BE]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** Thêm PDFBox `3.0.3` & Apache POI `5.3.0`, xây dựng `TextExtractorService` (trích xuất theo từng trang PDF `<= 20` trang, nhận diện PDF scan/ảnh `requiresOcr`, DOCX heading & bảng, TXT/MD) & `ChunkingService` (tách đoạn có overlap theo ranh giới câu/từ + giữ `pageNumber` & `sectionTitle`) + 9 unit tests (`TextExtractorServiceTest`, `ChunkingServiceTest`).
7. ~~`26. KAN-29` `[AI]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** `AiProperties` (`pulsewiki.ai`), `AiSuggestedMetadata` & `GeminiClient` (Multimodal OCR tiếng Việt chặn cứng ảnh nhạy cảm `422 PII_BLOCKED`, gợi ý Metadata JSON bọc `<document_context>` + fallback cục bộ, Batch Embedding 768 chiều `RETRIEVAL_DOCUMENT` / `RETRIEVAL_QUERY` trả `503 AI_SERVICE_UNAVAILABLE` khi thiếu key/lỗi) + 5 unit tests (`GeminiClientTest` dùng `MockRestServiceServer`).
8. ~~`27. KAN-30` `[BE]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** `POST /api/v1/idp/analyze` (`IdpController`, `IdpAnalyzeService`, `IdpMatchRepository`): kiểm tra Magic Bytes `<= 10MB`, quota lưu trữ, OCR an toàn (chặn ảnh scan nhạy cảm `422 PII_BLOCKED`), quét PII cục bộ trước khi gửi AI gợi ý Metadata, phát hiện tài liệu cũ trùng SHA-256 / `pg_trgm` kèm link & 2 lựa chọn `UPDATE_VERSION` / `CREATE_NEW` + `IdpAnalyzeIntegrationTest`.
9. ~~`28. KAN-31` `[BE]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** `POST /api/v1/idp/commit` & `POST /api/v1/documents/{id}/retry-index` (`IdpCommitService`, `IdpPersistenceTxService`, `DocumentIndexingService`, `DocumentChunkRepository`): tách `TX1` (`PENDING` / `SKIPPED`), che mờ PII + Chunking + Gemini Batch Embedding ngoài transaction, và `TX2` (`INDEXED` lưu `vector(768)` vào `document_chunks` hoặc `FAILED` cho phép Retry) + `IdpCommitServiceTest` (4) & `IdpCommitIntegrationTest` (3).
10. ~~`29. KAN-32` `[QA]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** Bộ kiểm thử nghiệm thu [At07IdpSecurityAndResilienceIntegrationTest](backend/src/test/java/com/pulsewiki/idp/integration/At07IdpSecurityAndResilienceIntegrationTest.java) (`AT-03`: chặn tuyệt đối PII thô gửi ra `GeminiClient` khi `analyze`/`commit` & ép `RESTRICTED_NO_AI` không tạo chunk; `AT-07`: phục hồi lỗi Embedding `FAILED → retry-index → INDEXED`; `AT-13`: phát hiện tài liệu cũ kèm link, nâng `v2.0 CURRENT` & vẫn tải được bản `v1.0 SUPERSEDED`).
11. ~~`30. KAN-51` `[FE]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** Trang Đọc, Soạn & Quản lý Phiên bản Wiki ([DocumentsListPage](frontend/src/pages/documents/DocumentsListPage.tsx), [DocumentDetailPage](frontend/src/pages/documents/DocumentDetailPage.tsx), [markdown.ts](frontend/src/utils/markdown.ts)): làm sạch HTML qua `DOMPurify`, soạn thảo Split-View với chống ghi đè `lockVersion`, lịch sử `CURRENT / SUPERSEDED / DRAFT`, tải file gốc từng phiên bản, so sánh Diff từng dòng, gắn cờ báo lỗi & nút `Retry` lập chỉ mục AI.
12. ~~`31. KAN-53` `[FE]`~~ **[DONE trên `feat/KAN-22-wiki-idp`]:** Trang Smart Upload IDP 2 cột ([SmartUploadPage](frontend/src/pages/documents/SmartUploadPage.tsx)): tải tệp `<= 10MB`, khai báo nhạy cảm, xem trước nội dung (`DOMPurify`) & cảnh báo PII cục bộ, phát hiện tài liệu cũ kèm link trực tiếp + 2 lựa chọn (`Cập nhật phiên bản mới` / `Tạo mới`), đánh giá sẵn sàng nội dung & nút `Retry` nếu Embedding lỗi.

---

### Sẵn sàng chuyển sang Nhóm 4 (`KAN-33`: Hybrid RAG, Tóm tắt/So sánh & FE Hỏi đáp AI)
Triển khai **Nhóm 4 (`KAN-33`: `32. KAN-34` → `39. KAN-52`)** trên nhánh `feat/KAN-33-hybrid-rag`:
1. ~~`32. KAN-34` `[BE]`~~ **[DONE trên `feat/KAN-33-hybrid-rag`]:** `HybridSearchRepository`, `RagPermissionContext`, `HybridSearchFilter`, `HybridSearchCandidate` (FTS `tsvector ('simple')` + `pgvector <=>` dùng chung mệnh đề SQL `WHERE` lọc `org_id`, quyền đọc `PUBLIC_ORG / DEPARTMENT / RESTRICTED + document_acl`, phiên bản `CURRENT`, `ai_indexable`, `index_status = 'INDEXED'`, `deleted_at IS NULL` & ngày hiệu lực) + `HybridSearchRepositoryTest` (4) & `HybridSearchRepositoryIntegrationTest` (4).
2. ~~`33. KAN-35` `[AI]`~~ **[DONE trên `feat/KAN-33-hybrid-rag`]:** `RrfFusionService` (`k = 60`, `topN = 15`), `RerankClient` (Cohere `rerank-multilingual-v3.0`, ngưỡng `>= 0.45`, `topN = 5`, ném `503 AI_SERVICE_UNAVAILABLE` khi lỗi/thiếu key để fallback), `RrfCandidate`, `RerankedCandidate`, `AiProperties.resolvedCohereRerankModel()` + `RrfFusionServiceTest` (2) & `RerankClientTest` (3).
3. ~~`34. KAN-36` `[AI]`~~ **[DONE trên `feat/KAN-33-hybrid-rag`]:** `RagService` (chặn `SYSTEM_ADMIN`, Hybrid Search → RRF → Rerank, `<document_context>` chống Prompt Injection, ép trích dẫn `[1]..[n]`, Output PII Guardrail `PiiScannerService.filterLlmOutput`, cảnh báo nguồn `NEEDS_REVIEW`/`CONFLICT`, Fallback Keyword FTS khi hết quota hoặc AI lỗi, trừ `ai_used_count` atomic & Audit `AI_QUERY`), `GeminiClient.generateRagAnswer(...)`, `RagController` (`POST /api/v1/rag/ask`) + `RagServiceTest` (4) & `RagControllerTest` (2).
4. ~~`35. KAN-37` `[BE]`~~ **[DONE trên `feat/KAN-33-hybrid-rag`]:** `KnowledgeGapRepository`, `KnowledgeGapService` (gom nhóm câu hỏi tương tự `pgvector cosine >= 0.85` trong `org_id` & `OPEN`, làm sạch PII trước khi lưu), tích hợp vào `RagService` khi `reranked.isEmpty()` + cập nhật `gemini-embedding-001` & `spring.config.import` `.env` + `KnowledgeGapServiceTest` (2) & `KnowledgeGapRepositoryIntegrationTest` (1).
5. ~~`36. KAN-38` `[QA]`~~ **[DONE trên `feat/KAN-33-hybrid-rag`]:** `SecurityRagAcceptanceIntegrationTest` (`AT-01` cô lập đa tenant & chặn `SYSTEM_ADMIN`, `AT-02` lọc quyền phòng ban & `RESTRICTED + ACL`, `AT-05` loại trừ tài liệu chưa hiệu lực/hết hạn, `AT-07` suy giảm êm sang FTS, `AT-08` `<document_context>` chống Prompt Injection & Output PII Guardrail, `AT-09` gom nhóm `Knowledge Gap` `frequency = 2` — 6/6 PASS trên Testcontainers `pgvector:pg16`).
6. ~~`37. KAN-39` `[AI]`~~ **[DONE trên `feat/KAN-33-hybrid-rag`]:** `DocumentSummaryService`, `DocumentAiAssistantController` (`POST /api/v1/documents/{id}/summarize`), `DocumentAiSummaryResponse`, `GeminiClient.summarizeDocument(...)` (chặn `ai_indexable = false` `403`, ưu tiên cache `ai_summary` không tốn quota, che mờ PII cục bộ trước khi gọi Gemini, lọc PII đầu ra, cập nhật model mặc định `gemini-3.5-flash-lite`) + `DocumentSummaryServiceTest` (4) & `DocumentAiAssistantControllerTest` (1).
7. ~~`38. KAN-40` `[BE]`~~ **[DONE trên `feat/KAN-33-hybrid-rag`]:** `DocumentCompareService` (Line-level Diff cục bộ bằng LCS hoạt động cả khi `ai_indexable = false` / hết quota / AI lỗi + Semantic Diff AI qua `GeminiClient.explainVersionDiff(...)` che mờ PII & lọc đầu ra), `GET /api/v1/documents/{id}/compare`, `DocumentCompareResponse`, `DiffLineItem`, `DiffChangeType` + `DocumentCompareServiceTest` (4) & `DocumentAiAssistantControllerTest` (2).
8. ~~`39. KAN-52` `[FE]`~~ **[DONE trên `feat/KAN-33-hybrid-rag`]:** Trang Hỏi đáp AI Split-View ([AskAiPage.tsx](frontend/src/pages/rag/AskAiPage.tsx), [rag.api.ts](frontend/src/api/rag.api.ts), [rag.types.ts](frontend/src/types/rag.types.ts), [document.api.ts](frontend/src/api/document.api.ts), [App.tsx](frontend/src/App.tsx), [AppShell.tsx](frontend/src/layouts/AppShell.tsx), [DocumentDetailPage.tsx](frontend/src/pages/documents/DocumentDetailPage.tsx)): Chat trích dẫn `[1]..[n]`, bộ lọc phòng ban/loại tài liệu, Citation Viewer highlight & cuộn tới đoạn gốc, Tóm tắt nhanh bằng AI, lưu lịch sử phiên chat theo user (`localStorage`) và nút quay lại đúng cuộc trò chuyện từ trang chi tiết tài liệu (`npm run build` PASS).

---

### Sẵn sàng chuyển sang Nhóm 5 (`KAN-48`: Auto-Triage, Change Proposal, Quota Mock & FE Dashboard)
Triển khai **Nhóm 5 (`KAN-48`: `40. KAN-41` → `48. KAN-55`)** trên nhánh `feat/KAN-48-triage-proposal-quota` (tách từ `main` `c683ccc`):
1. ~~`40. KAN-41` `[AI]`~~ **[DONE trên `feat/KAN-48-triage-proposal-quota`]:** `AutoTriageService` chấm Scorecard 5 tiêu chí (`PII_SAFE`, `META_COMPLETE`, `NO_CONFLICT`, `IMPACT_LEVEL`, `STRUCT_CLEAR`) & phân luồng 3 mức duyệt (`AUTO_APPROVE`, `QUICK_REVIEW`, `STRICT_REVIEW`) + `AutoTriageServiceTest` (4).
2. ~~`41. KAN-42` `[AI]`~~ **[DONE trên `feat/KAN-48-triage-proposal-quota`]:** `ConflictDetectionService`, `ConflictDetectionController` (`POST /api/v1/quality/check-impact`), `ChangeProposalEntity`, `ChangeProposalRepository`, `GeminiClient.detectDocumentConflicts(...)` (Pre-LLM PII scan, đối chiếu tối đa 5 tài liệu, tạo/cập nhật Proposal `PENDING`, đánh dấu `CONFLICT`, thông báo `Doc Owner` & Audit Log) + `ConflictDetectionServiceTest` (4) & `ConflictDetectionControllerTest` (1).
3. ~~`42. KAN-43` `[BE]`~~ **[DONE trên `feat/KAN-48-triage-proposal-quota`]:** `ChangeProposalService`, `ProposalStateTxService`, `ChangeProposalController` (`GET /api/v1/change-proposals`, `approve`, `batch-approve`, `reject`, `recheck`, chống nền cũ `STALE` `409 PROPOSAL_STALE`, Optimistic Locking `lock_version`, đánh dấu Proposal anh em `STALE`, re-index ngoài transaction `BR-CONS-01`) + `ChangeProposalServiceTest` (5) & `ChangeProposalControllerTest` (2).
4. ~~`43. KAN-44` `[BE]`~~ **[DONE trên `feat/KAN-48-triage-proposal-quota`]:** `ReviewReminderJob` (kích hoạt `SCHEDULED`, lưu trữ quá hạn `ARCHIVED`, nhắc rà soát `NEEDS_REVIEW`), `HealthDashboardController` (`GET /api/v1/dashboard/health`), `NotificationController` (`/api/v1/notifications/**`), `KnowledgeGapController` (`/api/v1/knowledge-gaps/**` `list / resolve / dismiss`) + `ReviewReminderJobTest` (1) & `HealthDashboardAndGapsControllerTest` (1).
5. **Việc kế tiếp:** `44. KAN-45` `[QA]` — Test TDD cho Auto-Triage 3 mức & duyệt Proposal đồng thời/nền cũ (`AT-06`, `AT-14`).
