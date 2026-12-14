# Trạng thái Hiện tại & Bàn giao Phiên (Current State / Handoff)

> **Cập nhật lần cuối:** `2026-12-14` · **Nhánh hiện tại:** `main` · **CI/CD:** Xanh 100% (4/4 jobs PASS)
> *File duy nhất cần đọc kèm [AGENTS.md](../AGENTS.md) khi bắt đầu phiên mới hoặc chuyển giao sang Agent khác.*

---

## 1. Tiến độ theo Kế hoạch Đợt 1 (`P0 Core MVP`)

- **Jira Project:** `KAN` (`PulseWiki` — `https://phuonglinhle.atlassian.net/jira/software/projects/KAN`)
- **GitHub Repo:** `https://github.com/phuonglinhle268/LePhuongLinh_PulseWiki`

| Nhóm / Epic | Jira | Trạng thái | Ghi chú chính |
|---|---|---|---|
| **Nhóm 1: Khung dự án, DB & Harness** | `KAN-4` (`KAN-5..13`, `KAN-87..96`) | **DONE** | Backend Gradle + Flyway `V1..V3` + Testcontainers `pgvector`, Frontend Vite + Tailwind + Stitch tokens, Eval Harness, CI/CD xanh 4/4 |
| **Nhóm 2: Auth, Multi-tenant, PII & Audit** | `KAN-14` (`KAN-15..21`, `KAN-97..108`) | **NEXT (Tiếp theo)** | Chưa bắt đầu — tạo nhánh `feat/KAN-14-auth-pii-audit` |
| **Nhóm 3: Wiki, Versioning, IDP & Auto-Triage** | `KAN-22` (`KAN-23..32`) | Pending | Phụ thuộc Nhóm 2 |
| **Nhóm 4: Hybrid RAG, Citations & Eval** | `KAN-33` (`KAN-34..47`) | Pending | Phụ thuộc Nhóm 3 |
| **Nhóm 5: Quality Loop, Proposals, Billing & FE Admin** | `KAN-48` (`KAN-49..56`) | Pending | Phụ thuộc Nhóm 4 |
| **Nhóm 6: Full Acceptance Test (`AT-01..14`) & Deploy** | `KAN-57` (`KAN-58..62`) | Pending | Hoàn thiện phát hành Đợt 1 |

---

## 2. Trạng thái Code, Hạ tầng & Kiểm chứng Mới nhất

- **Backend (`backend/`):**
  - Java 21 (`--release 21`) + Spring Boot `3.4.5` + Gradle Wrapper `9.9.4`.
  - Flyway migrations đã kiểm chứng thật trên `pgvector/pgvector:pg16`:
    - `V1__init_schema.sql`: 13 bảng P0 + `document_acl`, extensions `pgcrypto`, `vector`, `pg_trgm`.
    - `V2__indexes_and_fts.sql`: `HNSW`, `GIN ('simple')`, `idx_docs_rag_filter`, `idx_versions_hash`.
    - `V3__seed_plans_and_demo_orgs.sql`: 3 gói (`FREE 10GB`, `PRO 500GB`, `BUSINESS 2TB`), 2 org tách biệt (`alpha-tech`, `beta-corp`), 5 user demo (mật khẩu dev `PulseWiki@2026`), bộ tài liệu mẫu gồm `v1.0 SUPERSEDED` + `v2.0 CURRENT` và 1 tài liệu `RESTRICTED` (`ai_indexable = false`).
  - Test hiện có (5/5 PASS cả local lẫn CI): `HealthControllerTest`, `FlywayMigrationContractTest` (3 cases), `MigrationIntegrationTest` (Testcontainers `1.21.4`).
- **Frontend (`frontend/`):** ReactJS 18 + Vite 6 + TypeScript + Tailwind CSS (đã gắn token màu Stitch & `AppShell.tsx`, `src/api/client.ts`). `npm run build` PASS.
- **Eval (`eval/`):** `rag_eval_dataset.json` + `run_eval_harness.py` (`--dry-run` PASS).
- **CI/CD (`.github/workflows/`):**
  - `CI — Build & Test Harness` (`ci.yml`): Backend + Frontend + Eval **PASS** (0 warning, dùng `actions/checkout@v7`, `setup-java@v6`, `setup-node@v7`, `setup-python@v7`).
  - `CD — Deploy PulseWiki AI` (`deploy.yml`): Build Backend Docker Image **PASS**.

---

## 3. Lưu ý Môi trường & Quyết định Kỹ thuật Đã chốt

- **Múi giờ PostgreSQL 16 Docker:** Windows JDK có thể gửi `Asia/Saigon` (bị PostgreSQL 16 từ chối) → đã khóa `-Duser.timezone=Asia/Ho_Chi_Minh` trong `PulseWikiApplication.java` và `backend/build.gradle`.
- **Docker Engine 29.x + Testcontainers:** Bắt buộc giữ `testcontainers.version = '1.21.4'` trong `backend/build.gradle` để `MigrationIntegrationTest` không bị skip.
- **Gradle Wrapper trong Git:** Luôn giữ ngoại lệ `!backend/gradle/wrapper/gradle-wrapper.jar` trong `.gitignore` và `eol=lf` cho `backend/gradlew` trong `.gitattributes`.
- **Windows PowerShell:** Tránh tạo UTF-8 BOM khi viết file Java/SQL.
- **Giao diện Stitch:** 6 file HTML tại `docs/design/stitch/` là khung thẩm mỹ tham khảo; nội dung & luồng thực tế bám SRS `v3.0`.

---

## 4. Việc cần làm Ngay khi Mở Phiên Mới (Next Steps)

1. Tạo nhánh `feat/KAN-14-auth-pii-audit` từ `main` và chuyển các task Nhóm 2 trên Jira sang `In Progress`.
2. Triển khai lần lượt **Nhóm 2 (`KAN-15` → `KAN-21`)** theo TDD (`Red → Green → Refactor`):
   - `KAN-15`: JWT (`JwtService`, `UserPrincipal`, `JwtAuthFilter` kiểm tra `token_version` & `org.status`), `AuthController` (login/refresh/change-password, khóa 15p sau 5 lần sai).
   - `KAN-16`: `POST /api/v1/auth/register-workspace` (tạo Org, phòng ban `Chung`, gói `FREE`, `COMPANY_ADMIN`).
   - `KAN-17`: CRUD Phòng ban cố định (chặn xóa nếu còn tài liệu active), quản lý User/Role/Dept (tăng `token_version`), `PUT /api/v1/orgs/settings`.
   - `KAN-18`: Integration tests Auth, chống IDOR (`AT-01`) & thu hồi token tức thì (`AT-04`).
   - `KAN-19`: `PiiScannerService` cục bộ (Regex VN + quy tắc bảng lương + 3 chế độ `BLOCK / MASK_BEFORE_AI / RESTRICTED_NO_AI` + Output Filter).
   - `KAN-20`: `AuditService` append-only (0 raw PII) + `GET /api/v1/audit-logs`.
   - `KAN-21`: TDD tests cho PII & Audit (`AT-03`, `AT-10`).
3. Sau khi pass toàn bộ test & CI xanh, cập nhật lại file `docs/CURRENT_STATE.md` này và chuyển trạng thái Jira Nhóm 2 sang `Done`.
