# Trạng thái Hiện tại & Bàn giao Phiên (Current State / Handoff)

> **Cập nhật lần cuối:** `2026-12-31` · **Nhánh hiện tại:** `feat/KAN-158-hr-lifecycle-and-audit` (đã hoàn tất Nhóm 8, sẵn sàng PR vào `main`) · **CI/CD (`main`):** Xanh 100% (đã gộp hết Wave 1 tới `KAN-59` & Nhóm 7 `KAN-157`)
> *File duy nhất cần đọc kèm [AGENTS.md](../AGENTS.md) khi bắt đầu phiên mới hoặc chuyển giao sang Agent khác.*

---

## 1. Tiến độ theo Lộ trình Cắt Lát Dọc (Vertical Slice — Wave 1 & Wave 2)

- **Jira Project:** `KAN` (`PulseWiki` — `https://phuonglinhle.atlassian.net/jira/software/projects/KAN`)
- **GitHub Repo:** `https://github.com/phuonglinhle268/LePhuongLinh_PulseWiki`
- **Kế hoạch:** [Wave 1 P0 MVP](plans/2026-12-14-wave1-p0-mvp-plan.md) · [Wave 2 Hoàn thiện & P1 (`29/12 → 13/01/2027`)](plans/2026-12-29-wave2-p1-completion-plan.md)

| Nhóm / Epic | Jira | Trạng thái | Đầu ra chạy được cuối chặng |
|---|---|---|---|
| **Nhóm 1: Hạ tầng, Context & Database** | `KAN-4` (`01. KAN-5` → `09. KAN-13`) | **DONE (`main`)** | Backend Gradle + Flyway `V1..V3` + Testcontainers `pgvector`, Frontend Vite/Tailwind, Eval Harness, CI/CD xanh 4/4 |
| **Nhóm 2: Auth, Tổ chức, PII, Audit & FE Login/Admin** | `KAN-14` (`10. KAN-15` → `19. KAN-56`) | **DONE (`main`)** | Đăng ký/đăng nhập JWT trên web, quản trị Phòng ban/User/PII/Audit Log + test `AT-01/03/04/10` |
| **Nhóm 3: Lõi Wiki, Phiên bản, Smart Upload IDP & FE Workspace** | `KAN-22` (`20. KAN-23` → `31. KAN-53`) | **DONE (`main`)** | Đọc/soạn Wiki, upload IDP phát hiện tài liệu cũ + 2 lựa chọn, `v1.0/v2.0` trên web + test `AT-03/07/13` |
| **Nhóm 4: Hybrid RAG, Tóm tắt/So sánh & FE Hỏi đáp AI** | `KAN-33` (`32. KAN-34` → `39. KAN-52`) | **DONE (`main`)** | Hỏi đáp AI Split-View có citation `[1]..[n]`, tóm tắt & diff 2 phiên bản + Security RAG Harness |
| **Nhóm 5: Auto-Triage, Change Proposal, Quota Mock & FE Dashboard** | `KAN-48` (`40. KAN-41` → `48. KAN-55`) | **DONE (`main`)** | Scorecard 5 tiêu chí, duyệt Diff Proposal / `STALE`, Health Dashboard & Quota gói mock + test `AT-06/11/14` |
| **Nhóm 6: AI Eval Harness, Review, Fixbug & Deployment** | `KAN-57` (`49. KAN-58` → `53. KAN-62`) | **In Progress** | `KAN-58` & `KAN-59` **DONE (`main`)**; `KAN-60..62` dời sang **Chặng Release Cuối (`11/01 → 13/01/2027`)** sau Wave 2 |
| **Nhóm 7 (Wave 2 — Ưu tiên 1): Khép kín Đang dở & Hồ sơ Cá nhân** | `KAN-157` (`54. KAN-161` → `58. KAN-165`) | **DONE (`main`)** | Hoàn tất `/profile` 5 vai trò (+ avatar), `BillingTab`, Chuông Thông báo (+ `/notifications`), UI `document_acl` (+ Landing Page) |
| **Nhóm 8 (Wave 2 — Ưu tiên 2): Vòng đời Nhân sự & Kiểm toán** | `KAN-158` (`59. KAN-166` → `63. KAN-170`) | **DONE (`feat/KAN-158-hr-lifecycle-and-audit`)** | Offboarding bàn giao hàng loạt, Import CSV, `JOIN_REQUEST` mã mời (`/join`), Lịch sử gia nhập (`V7`) & Xuất `Audit Log` CSV |
| **Nhóm 9 (Wave 2 — Ưu tiên 3): Nền tảng `SYSTEM_ADMIN`** | `KAN-159` (`64. KAN-171` → `66. KAN-173`) | **Pending** | `SystemAdminController` + `/platform` (Tenants, Plans, duyệt `ENTERPRISE`, 0 lộ tài liệu) |
| **Nhóm 10 (Wave 2 — Ưu tiên 4): Billing Production & Soft-Limit** | `KAN-160` (`67. KAN-174` → `70. KAN-177`) | **Pending** | Add-on, Proration, `Invoices`, `GRACE_PERIOD` 7 ngày + Soft-Limit (`AT-12`) & VNPay Sandbox |

---

## 2. Trạng thái Code, Hạ tầng & Kiểm chứng Mới nhất

- **Backend (`backend/`):**
  - Java 21 (`--release 21`) + Spring Boot `3.4.5` + Gradle Wrapper `9.9.4`.
  - Flyway migrations đã kiểm chứng thật trên `pgvector/pgvector:pg16`:
    - `V1__init_schema.sql`: 13 bảng P0 + `document_acl`, extensions `pgcrypto`, `vector`, `pg_trgm`.
    - `V2__indexes_and_fts.sql`: `HNSW`, `GIN ('simple')`, `idx_docs_rag_filter`, `idx_versions_hash`.
    - `V3__seed_plans_and_demo_orgs.sql`: 3 gói (`FREE 10GB`, `PRO 500GB`, `BUSINESS 2TB`), 2 org tách biệt (`alpha-tech`, `beta-corp`), 5 user demo (mật khẩu dev `PulseWiki@2026`), bộ tài liệu mẫu gồm `v1.0 SUPERSEDED` + `v2.0 CURRENT` và 1 tài liệu `RESTRICTED` (`ai_indexable = false`).
    - `V4__fix_demo_user_passwords.sql`: sửa hash BCrypt(10) của 5 user demo từ `V3` khớp thật với `PulseWiki@2026` bằng `pgcrypto`.
    - `V5__add_user_avatar_url.sql`, `V6__wave2_join_requests_and_invite_code.sql`, `V7__wave2_join_request_reject_reason.sql`: bổ sung `avatar_url`, bảng `join_requests` + `join_code`, và cột `reject_reason`.
  - Test hiện có (đều PASS trên Testcontainers `1.21.4` & JDK 21/24/26):
    - **Nhóm 1 & 2:** `JwtServiceTest` (7), `JwtAuthFilterTest` (7), `AuthServiceTest` (11), `WorkspaceRegistrationServiceTest` (5), `OrgAdminServicesTest` (8), `PiiScannerServiceTest` (8), `AuditServiceTest` (3), `AuthIntegrationTest` (7), `RegisterWorkspaceIntegrationTest` (5), `OrgAdminIntegrationTest` (4), `At01MultiTenantIdorIntegrationTest` (4), `At04TokenRevocationAndOffboardingIntegrationTest` (5), `PiiScannerControllerIntegrationTest` (2), `AuditLogIntegrationTest` (3), `At03PreLlmPiiDefenseIntegrationTest` (4), `At10ImmutableAuditTrailIntegrationTest` (2), `HealthControllerTest` (1), `FlywayMigrationContractTest` (3), `MigrationIntegrationTest` (1).
    - **Nhóm 3:** `FileValidationServiceTest` (9), `FileStorageServiceTest` (3), `DocumentCrudIntegrationTest`, `DocumentLifecycleIntegrationTest`, `DocumentFileAndFlagIntegrationTest`, `At13DocumentLifecycleAndVersioningIntegrationTest`, `TextExtractorServiceTest` (6), `ChunkingServiceTest` (3), `GeminiClientTest` (5), `IdpAnalyzeIntegrationTest` (3), `IdpCommitServiceTest` (4), `IdpCommitIntegrationTest` (3), `At07IdpSecurityAndResilienceIntegrationTest` (3).
    - **Nhóm 4:** `HybridSearchRepositoryTest` (4), `HybridSearchRepositoryIntegrationTest` (4), `RrfFusionServiceTest` (2), `RerankClientTest` (3), `RagServiceTest` (4), `RagControllerTest` (2), `KnowledgeGapServiceTest` (2), `KnowledgeGapRepositoryIntegrationTest` (1), `SecurityRagAcceptanceIntegrationTest` (6 — `AT-01/02/05/07/08/09`), `DocumentSummaryServiceTest` (4), `DocumentCompareServiceTest` (4), `DocumentAiAssistantControllerTest` (2).
    - **Nhóm 5 & 6 (`KAN-58/59`):** `AutoTriageServiceTest` (4), `ConflictDetectionServiceTest` (4), `ConflictDetectionControllerTest` (1), `ChangeProposalServiceTest` (5), `ChangeProposalControllerTest` (2), `ReviewReminderJobTest` (1), `HealthDashboardAndGapsControllerTest` (1), `QualityAcceptanceIntegrationTest` (3 — `AT-06/14`, `UC-18/19`), `QuotaGuardServiceTest` (2), `BillingControllerTest` (1), `At11BillingQuotaIntegrationTest` (`AT-11`). Tổng kiểm chứng `KAN-59`: **55 suites / 201 tests** PASS trên Testcontainers `pgvector:pg16`.
- **Frontend (`frontend/`):** ReactJS 18 + Vite 6 + TypeScript + Tailwind CSS (Fresh Warm Editorial), cấu trúc phân tầng (`api/`, `types/`, `hooks/`, `utils/`, `layouts/`, `components/common/`, `pages/{auth,dashboard,admin,documents,rag,triage,health}/`). Đã có `AppShell`, Login/Register, Trang Quản trị 5 Tab (riêng `BillingMockTab` & Chuông Thông báo chờ nối API ở Wave 2), Kho Wiki & Chi tiết (`/documents`, `/documents/:id`), Smart Upload IDP (`/idp/upload`), Hỏi đáp AI Split-View (`/rag`), Duyệt Đề xuất & Auto-Triage (`/triage`), và Health Dashboard (`/health`). `npm run build` (`tsc -b && vite build`, `1642 modules`) PASS.
- **Eval (`eval/`):** `rag_eval_dataset.json` (18 câu tiếng Việt) + `run_eval_harness.py` (`--dry-run` PASS).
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

- **Đã hoàn tất Wave 1 (phần tính năng):** Toàn bộ `01. KAN-5` → `50. KAN-59` đã xong và hợp nhất về `main` (`4f3452c`). Chi tiết lịch sử xem tại [Wave 1 Plan](plans/2026-12-14-wave1-p0-mvp-plan.md).
- **Việc kế tiếp — Wave 2 (`29/12/2026 → 10/01/2027`):** Triển khai theo [Wave 2 Plan](plans/2026-12-29-wave2-p1-completion-plan.md) từ **Nhóm 7 (`KAN-157` — Ưu tiên 1)**:
  1. Tạo nhánh `feat/KAN-157-profile-and-wiring` từ `main` (`4f3452c`).
- **Đã hoàn tất Nhóm 7 (`KAN-157` — `54. KAN-161` → `58. KAN-165`):** Đã đẩy toàn bộ lên nhánh `feat/KAN-157-profile-and-wiring` (sẵn sàng mở PR merge vào `main`):
  - `54. KAN-161` *(mở rộng: cột `avatar_url` via `V5__add_user_avatar_url.sql`, upload ảnh cục bộ & gắn link URL)* & `55. KAN-162` (`/profile`).
  - `56. KAN-163` (`BillingTab.tsx` nối thật `/api/v1/billing/*`) & **mở rộng UI**: Trang Landing công khai (`LandingPage.tsx` tại `/` khi chưa đăng nhập) + ô tick Điều khoản bắt buộc (`RegisterWorkspaceForm.tsx`).
  - `57. KAN-164` (Chuông Thông báo trên `AppShell`) & **mở rộng**: `POST /api/v1/notifications/read-all` ("Đọc tất cả"), realtime polling 15 giây, trang `/notifications` (`NotificationsPage.tsx` có tìm kiếm, lọc trạng thái/loại/sắp xếp, Xóa lọc) và Modal xem chi tiết 1 thông báo.
  - `58. KAN-165` (`DocumentAclModal.tsx` trên `DocumentDetailPage.tsx`) & **mở rộng**: `GET /api/v1/documents/share-candidates` cho `DOC_OWNER`/`COMPANY_ADMIN` lấy danh sách thành viên cùng `org_id`.
- **Đã hoàn tất Nhóm 8 (`KAN-158` — `59. KAN-166` → `63. KAN-170`):** Đã hoàn thiện & đẩy lên nhánh `feat/KAN-158-hr-lifecycle-and-audit` (sẵn sàng mở PR merge vào `main`):
  - `59. KAN-166`: `[BE]` Offboarding bàn giao tài liệu hàng loạt (`UC-03`).
  - `60. KAN-167`: `[BE]` Import CSV nhân sự, luồng `JOIN_REQUEST` + mã mời công ty (`V6`) & xoay mã mời.
  - `61. KAN-168`: `[BE]` Xuất `Audit Log` CSV chuẩn UTF-8 BOM dễ đọc trong Excel (`[REDACTED]` PII & chống CSV Formula Injection).
  - `62. KAN-169`: Bộ kiểm thử nghiệm thu QA Nhóm 8 (`Group8HrAndAuditAcceptanceIntegrationTest`).
  - `63. KAN-170` (`[FE]` UI Nhân sự, CSV Import, `/join`, Audit Export) & **mở rộng làm thêm**:
    - Lý do từ chối yêu cầu gia nhập (`V7__wave2_join_request_reject_reason.sql`, `RejectJoinRequestBody.java`) + tách hàng đợi chờ duyệt và **Lịch sử yêu cầu gia nhập** (tìm kiếm, lọc, sắp xếp, phân trang, xem chi tiết modal, xóa bản ghi đã xử lý `DELETE /api/v1/join-requests/{id}`).
    - Thông báo realtime + Toast góc trên bên phải (5s) khi có yêu cầu gia nhập mới, duyệt/từ chối, đổi vai trò/phòng ban, xoay mã mời (kèm mã mới); sửa validate email đăng nhập (`validation.ts`) để hỗ trợ mọi domain (kể cả `@gmail.com`).
    - Cải tiến UX `UsersTab.tsx`: modal xác nhận trước khi từ chối/xóa; gộp mã mời + icon copy thành 1 nút; hover dòng thành viên rõ hơn; bấm tên thành viên xem chi tiết; bọc toàn bộ modal qua `createPortal(..., document.body)` chống dính đầu trang khi cuộn; ghim tài khoản đang đăng nhập (`Bạn`) lên đầu bảng; khóa tự chỉnh vai trò của chính mình; chuẩn hóa sắp xếp mới nhất lên đầu (`OrderByCreatedAtDesc`) cho nhân sự & phòng ban.
- **Việc kế tiếp — Nhóm 9 (`KAN-159` — Ưu tiên 3):**
  1. Merge PR `feat/KAN-158-hr-lifecycle-and-audit` vào `main`, sau đó tách nhánh `feat/KAN-159-system-admin-platform` từ `main`.
  2. Bắt đầu từ `64. KAN-171` (`[BE]` `SystemAdminController` & `/platform`: Tenants, Plans, duyệt `ENTERPRISE`, 0 lộ tài liệu).
- **Chặng Release Cuối (`11/01 → 13/01/2027`):** Sau khi xong Wave 2 (Nhóm 7–10), thực hiện `51. KAN-60` (Review & Refactor tổng thể), `52. KAN-61` (`Dockerfile` & `deploy.yml` Live) và `53. KAN-62` (Live Demo & `README.md`).
