# Trạng thái Hiện tại & Bàn giao Phiên (Current State / Handoff)

> **Cập nhật lần cuối:** `2026-12-16` · **Nhánh hiện tại:** `feat/KAN-14-auth-pii-audit` · **CI/CD (`main`):** Xanh 100% (4/4 jobs PASS)
> *File duy nhất cần đọc kèm [AGENTS.md](../AGENTS.md) khi bắt đầu phiên mới hoặc chuyển giao sang Agent khác.*

---

## 1. Tiến độ theo Lộ trình Cắt Lát Dọc (Vertical Slice — Đợt 1 `P0 Core MVP`)

- **Jira Project:** `KAN` (`PulseWiki` — `https://phuonglinhle.atlassian.net/jira/software/projects/KAN`)
- **GitHub Repo:** `https://github.com/phuonglinhle268/LePhuongLinh_PulseWiki`
- **Chiến lược triển khai:** Mỗi nhóm kết hợp **BE + QA + FE** (Vertical Slice) để test đầu-cuối trực tiếp trên trình duyệt ngay khi xong từng chặng.

| Nhóm / Epic | Jira (Thứ tự `01.` → `53.`) | Trạng thái | Đầu ra chạy được cuối chặng |
|---|---|---|---|
| **Nhóm 1: Hạ tầng, Context & Database** | `KAN-4` (`01. KAN-5` → `09. KAN-13`) | **DONE** | Backend Gradle + Flyway `V1..V3` + Testcontainers `pgvector`, Frontend Vite/Tailwind, Eval Harness, CI/CD xanh 4/4 |
| **Nhóm 2: Auth, Tổ chức, PII, Audit & FE Login/Admin** | `KAN-14` (`10. KAN-15` → `19. KAN-56`) | **DONE (`feat/KAN-14-auth-pii-audit`)** | Đăng ký/đăng nhập JWT trên web, quản trị Phòng ban/User/PII/Audit Log + test `AT-01/03/04/10` |
| **Nhóm 3: Lõi Wiki, Phiên bản, Smart Upload IDP & FE Workspace** | `KAN-22` (`20. KAN-23` → `31. KAN-53`) | **NEXT (Tiếp theo)** | Đọc/soạn Wiki, upload IDP phát hiện tài liệu cũ + 2 lựa chọn, `v1.0/v2.0` trên web + test `AT-03/07/13` |
| **Nhóm 4: Hybrid RAG, Tóm tắt/So sánh & FE Hỏi đáp AI** | `KAN-33` (`32. KAN-34` → `39. KAN-52`) | Pending | **Core Product Demo:** Hỏi đáp AI Split-View có citation `[1]..[n]`, tóm tắt & diff 2 phiên bản + Security RAG Harness |
| **Nhóm 5: Auto-Triage, Change Proposal, Quota Mock & FE Dashboard** | `KAN-48` (`40. KAN-41` → `48. KAN-55`) | Pending | Scorecard 5 tiêu chí, duyệt Diff Proposal / `STALE`, Health Dashboard & Quota gói mock + test `AT-06/11/14` |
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
  - Test hiện có (90/90 PASS trên Testcontainers `1.21.4` & JDK 21/24/26): `JwtServiceTest` (7), `JwtAuthFilterTest` (7), `AuthServiceTest` (11), `WorkspaceRegistrationServiceTest` (5), `OrgAdminServicesTest` (8), `PiiScannerServiceTest` (8), `AuditServiceTest` (3), `AuthIntegrationTest` (7), `RegisterWorkspaceIntegrationTest` (5), `OrgAdminIntegrationTest` (4), `At01MultiTenantIdorIntegrationTest` (4), `At04TokenRevocationAndOffboardingIntegrationTest` (5), `PiiScannerControllerIntegrationTest` (2), `AuditLogIntegrationTest` (3), `At03PreLlmPiiDefenseIntegrationTest` (4), `At10ImmutableAuditTrailIntegrationTest` (2), `HealthControllerTest` (1), `FlywayMigrationContractTest` (3), `MigrationIntegrationTest` (1).
- **Frontend (`frontend/`):** ReactJS 18 + Vite 6 + TypeScript + Tailwind CSS (Fresh Warm Editorial). Đã hoàn thiện cấu trúc phân tầng (`api/`, `types/`, `hooks/`, `utils/`, `layouts/`, `components/common/`, `pages/{auth,dashboard,admin}/`) cho `KAN-49`, `KAN-50`, `KAN-56`: `api/client.ts` (JWT Bearer + auto-refresh single-flight + tự đăng xuất khi `AUTH_TOKEN_REVOKED`), `AppShell` (`Ctrl+K` tìm nhanh, thông báo, Sidebar cây phòng ban cố định), trang Đăng nhập / Đăng ký Workspace / Đổi mật khẩu, và Trang Quản trị Công ty 5 Tab (Phòng ban, Thành viên & Offboarding, Chính sách PII + Sandbox quét thử, Nhật ký Kiểm toán bất biến, Gói cước Freemium mock). `npm run build` (`tsc -b && vite build`) PASS.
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

Triển khai trọn vẹn **Nhóm 2 (`KAN-14`: `10. KAN-15` → `19. KAN-56`)** theo TDD (`Red → Green → Refactor`) rồi test đầu-cuối trên trình duyệt:
1. ~~`10. KAN-15` `[BE]`~~ **[DONE trên `feat/KAN-14-auth-pii-audit`]:** JWT (`JwtService`, `UserPrincipal`, `JwtAuthFilter` kiểm tra `token_version` & `org.status`), `AuthController` (`login`, `refresh`, `change-password`, `me`, khóa 15p sau 5 lần sai), `AuditEventService` (append-only, 0 PII), `V4__fix_demo_user_passwords.sql`, chuẩn hóa phân tầng thư mục BE/FE.
2. ~~`11. KAN-16` `[BE]`~~ **[DONE trên `feat/KAN-14-auth-pii-audit`]:** `POST /api/v1/auth/register-workspace` (tạo Org + `join_code` + slug tự động hỗ trợ tiếng Việt, phòng ban mặc định `Chung`, gói `FREE` qua `billing.SubscriptionProvisioningService`, tài khoản `COMPANY_ADMIN`, trả JWT dùng ngay, validate chặt họ tên/email, chặn trùng email/slug `409`).
3. ~~`12. KAN-17` `[BE]`~~ **[DONE trên `feat/KAN-14-auth-pii-audit`]:** CRUD Phòng ban cố định (`/api/v1/departments/**`, kiểm tra trần `max_departments` gói, chặn xóa `409 DEPARTMENT_HAS_ACTIVE_DOCS`), quản lý User/Role/Dept (`/api/v1/users/**`, tăng `token_version` thu hồi JWT tức thì, bắt buộc bàn giao `reassignOwnerId` khi khóa `Doc Owner`, bảo vệ Admin cuối cùng), `GET/PUT /api/v1/orgs/settings` (`reviewCycleDays`, `piiPolicy`, `ragMinRerankScore`), + hỗ trợ JDK 21/24/26 trong `build.gradle`.
4. ~~`13. KAN-18` `[QA]`~~ **[DONE trên `feat/KAN-14-auth-pii-audit`]:** Bộ Integration Test nghiệm thu bảo mật `AT-01` ([At01MultiTenantIdorIntegrationTest](backend/src/test/java/com/pulsewiki/auth/integration/At01MultiTenantIdorIntegrationTest.java): chống giả mạo `orgId`, IDOR chéo org `404`, cô lập `SYSTEM_ADMIN`, ranh giới RBAC) & `AT-04` ([At04TokenRevocationAndOffboardingIntegrationTest](backend/src/test/java/com/pulsewiki/auth/integration/At04TokenRevocationAndOffboardingIntegrationTest.java): offboarding bàn giao `Doc Owner` + dọn `document_acl`, thu hồi JWT/Refresh tức thì khi đổi phòng ban/đổi mật khẩu đa phiên/tạm ngưng org, bảo vệ Admin cuối cùng).
5. ~~`14. KAN-19` `[BE]`~~ **[DONE trên `feat/KAN-14-auth-pii-audit`]:** `PiiScannerService` cục bộ Pre-LLM (Regex VN: CCCD, CMND, SĐT, STK ngân hàng, MST cá nhân, Email cá nhân + quy tắc bảng lương/payslip không báo nhầm quy định chung `BR-DATA-01` + 3 chế độ `BLOCK / MASK_BEFORE_AI / RESTRICTED_NO_AI` + Output PII Guardrail `filterLlmOutput`) & API quét thử `POST /api/v1/security/pii/scan`.
6. ~~`15. KAN-20` `[BE]`~~ **[DONE trên `feat/KAN-14-auth-pii-audit`]:** `AuditEventService` append-only tự động lọc 0 raw PII / 0 secret (lồng qua `PiiScannerService`), `AuditLogQueryRepository` + `AuditLogService` + `GET /api/v1/audit-logs` phân trang (`PagedResponse`, tối đa 100 dòng/trang, lọc `action`/`actorId`/`targetType`/`targetId`/`from`/`to`, `COMPANY_ADMIN` xem toàn org, `DOC_OWNER` xem phòng ban phụ trách, chặn `VIEWER`/`EDITOR`/`SYSTEM_ADMIN`).
7. ~~`16. KAN-21` `[QA]`~~ **[DONE trên `feat/KAN-14-auth-pii-audit`]:** Bộ kiểm thử nghiệm thu `AT-03` ([At03PreLlmPiiDefenseIntegrationTest](backend/src/test/java/com/pulsewiki/audit/integration/At03PreLlmPiiDefenseIntegrationTest.java): `BLOCK` bảng lương `422` 0 raw PII, `RESTRICTED_NO_AI`, `MASK_BEFORE_AI` không báo nhầm quy định chung, Output Guardrail) & `AT-10` ([At10ImmutableAuditTrailIntegrationTest](backend/src/test/java/com/pulsewiki/audit/integration/At10ImmutableAuditTrailIntegrationTest.java): chuỗi hành động bảo mật liên hoàn ghi đủ với 0% mật khẩu/JWT/raw PII trong DB, chặn `POST/PUT/PATCH/DELETE`, cô lập tenant).
8. ~~`17. KAN-49` `[FE]`~~ **[DONE trên `feat/KAN-14-auth-pii-audit`]:** `api/client.ts` (Bearer JWT, single-flight auto-refresh `401 AUTH_TOKEN_EXPIRED`, auto-logout `401 AUTH_TOKEN_REVOKED`, tùy chọn Ghi nhớ đăng nhập `localStorage`/`sessionStorage`), `AuthProvider` (`useAuth`), `AppShell` (Logo `PulseWikiLogo`, Header tìm nhanh `Ctrl+K`, popover Thông báo & Hồ sơ có nút `X` + đóng ngoài màn hình/`Esc`, Sidebar cây phòng ban cố định tải từ `GET /api/v1/departments`), `WorkspaceHomePage` (Hero Editorial + chòm sao AI).
9. ~~`18. KAN-50` `[FE]`~~ **[DONE trên `feat/KAN-14-auth-pii-audit`]:** Khung `AuthLayout` Editorial AI (nền chuyển sắc đa lớp + minh họa Mạng Tri thức AI xuyên suốt), Trang Đăng nhập (`LoginPage` có `PasswordInput` ẩn/hiện, ghi nhớ đăng nhập, lỗi đỏ dưới từng trường), Trang Đăng ký Workspace (`RegisterWorkspacePage`), và hộp thoại Đổi mật khẩu (`ChangePasswordModal`).
10. ~~`19. KAN-56` `[FE]`~~ **[DONE trên `feat/KAN-14-auth-pii-audit`]:** Trang Quản trị Công ty 5 Tab (`CompanyAdminPage`): Tab 1 Phòng ban cố định (`DepartmentsTab`), Tab 2 Thành viên & Vai trò (`UsersTab` + modal vô hiệu hóa & bàn giao `reassignOwnerId`), Tab 3 Bảo vệ PII & Chu kỳ rà soát (`PiiPolicyTab` + hộp quét thử PII), Tab 4 Nhật ký Kiểm toán bất biến (`AuditLogsTab`), Tab 5 Gói cước & Hạn mức (`BillingMockTab`).
11. **Chặng kế tiếp:** Merge/PR `feat/KAN-14-auth-pii-audit` vào `main`, chuyển Jira Nhóm 2 sang `Done`, rồi mở nhánh Epic **`feat/KAN-22-wiki-idp`** để bắt đầu **Nhóm 3 (`20. KAN-23` → `31. KAN-53`)**.
