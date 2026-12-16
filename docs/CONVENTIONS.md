# Quy chuẩn Thực thi (Engineering, UI & Git Conventions) — PulseWiki AI

> Sổ tay quy chuẩn về Git, Code Backend/Frontend, UI Design System, Testing và đồng bộ Jira cho toàn dự án PulseWiki AI.

---

## 1. Quy ước Git, Nhánh & Commit

### 1.1. Chiến lược Nhánh
- **`main`:** Luôn ở trạng thái build & test **xanh CI/CD**; không đẩy code lỗi hoặc dở dang.
- **Nhánh phát triển:** Chỉ tạo nhánh theo từng **Nhóm / Epic lớn** (không tạo nhánh riêng lẻ cho từng task con bên trong Epic):
  - Nhóm / Epic tính năng mới: `feat/KAN-<epic-id>-<mo-ta-kebab>` (VD: `feat/KAN-14-auth-pii-audit`, `feat/KAN-22-wiki-idp`)
  - Sửa lỗi độc lập: `fix/KAN-<id>-<mo-ta-kebab>` (VD: `fix/KAN-25-rag-pre-filter`)
  - Tài liệu / hạ tầng: `chore/KAN-<id>-<mo-ta-kebab>` hoặc `docs/KAN-<id>-<mo-ta-kebab>`

### 1.2. Quy ước Commit (Conventional Commits)
- Định dạng bắt buộc: `<type>(<scope>): <mô tả ngắn gọn> [KAN-xx]`
- `type`: `feat` | `fix` | `test` | `refactor` | `docs` | `chore` | `ci` | `style`
- `scope`: `auth` | `doc` | `idp` | `rag` | `quality` | `audit` | `billing` | `db` | `fe` | `eval` | `ci` | `context`
- **Nguyên tắc nguyên tử:** 1 commit = 1 đầu việc trọn vẹn, có thể đọc diff dễ hiểu và rollback an toàn (không gom cả chục task vào 1 commit).

### 1.3. Pre-push Gate (Kiểm tra trước khi push)
- Chạy pass bộ kiểm chứng tương ứng phần sửa (`./gradlew test --no-daemon`, `npm run build`, `python eval/run_eval_harness.py --dry-run`).
- Kiểm tra `git status`: tuyệt đối không commit `.env`, API key, file tạm Office (`~$*.docx`), `*.tsbuildinfo`, file upload trong `storage/`.
- Giữ `backend/gradle/wrapper/gradle-wrapper.jar` trong Git và giữ line ending `LF` + quyền thực thi (`100755`) cho `backend/gradlew`.

---

## 2. Quy chuẩn Backend (Java 21 + Spring Boot 3 + Gradle)

- **Build tool:** Chỉ dùng **Gradle Wrapper** (`./gradlew` / `.\gradlew.bat`), không chuyển sang Maven.
- **Cấu trúc bắt buộc cho mỗi module** trong `com.pulsewiki.<module>` *(tuyệt đối không dồn phẳng nhiều tầng vào 1 thư mục)*:
  - `controller/` — Chỉ nhận/validate request (`@Valid`), gọi `Service`, trả `ResponseEntity` (không viết business logic hay truy vấn DB trong Controller).
  - `service/` — Chứa nghiệp vụ, kiểm tra quyền, gọi `AuditEventService`, quản lý transaction (`@Transactional` ngắn, tách khỏi HTTP AI).
  - `repository/` — Spring Data JPA / `JdbcTemplate` cho Native SQL (`pgvector` / `tsvector`).
  - `model/entity/` & `model/enums/` — Tách riêng JPA Entity và Enum domain khỏi DTO.
  - `dto/request/` & `dto/response/` — Tách riêng Request DTO và Response DTO (dùng Java `record` bất biến).
  - `security/` *(với module `auth`)* — `JwtService`, `JwtAuthFilter`, `JwtProperties`, `JwtClaims`, `UserPrincipal`.
  - Riêng `com.pulsewiki.common/` chia rõ: `config/`, `controller/`, `exception/`, `dto/response/`.
  - Cây `src/test/java/com/pulsewiki/...` gương theo đúng cấu trúc package của `src/main/java`.
- **Flyway Migration:** Đặt tại `backend/src/main/resources/db/migration/` theo chuẩn `V<số>__<mo_ta_snake_case>.sql`. **Không sửa file migration đã chạy/đã merge**, luôn tạo version `V<n+1>` mới.
- **Múi giờ & Encoding:** UTF-8 không BOM (không tạo BOM khi sinh file trên Windows); giữ `-Duser.timezone=Asia/Ho_Chi_Minh`.
- **Chú thích & Comment code:** Bắt buộc viết **Javadoc và comment nội dòng rõ ràng bằng tiếng Việt** (có dấu đầy đủ) giải thích vai trò class, quy tắc nghiệp vụ (`BR-*`, `UC-*`, `AT-*`) và các bước xử lý bảo mật quan trọng cho cả Backend, Frontend và Test.
- **Logging:** Dùng SLF4J có cấu trúc; tuyệt đối không log mật khẩu, JWT, nội dung tài liệu `RESTRICTED` hoặc raw PII.

---

## 3. Quy chuẩn Frontend (ReactJS 18 + Vite + TypeScript + Tailwind)

- **Cấu trúc bắt buộc trong `frontend/src/`** *(chia rõ theo chức năng & tầng, không dồn phẳng)*:
  - `api/` — `client.ts` (HTTP wrapper tập trung: tự gắn `Authorization: Bearer`, tự refresh khi `401 AUTH_TOKEN_EXPIRED`, chuẩn hóa bắt lỗi `error` theo [API_CONTRACT.md](API_CONTRACT.md)) và tách riêng file API theo module (`auth.api.ts`, `org.api.ts`, `document.api.ts`, `rag.api.ts`...).
  - `types/` — Tách Interface/Enum TypeScript theo module (`common.types.ts`, `auth.types.ts`, `document.types.ts`...) khớp 100% với [API_CONTRACT.md](API_CONTRACT.md).
  - `layouts/` — Khung bố cục dùng chung (`AppShell.tsx`, `AuthLayout.tsx`).
  - `components/common/` & `components/<domain>/` — Tách UI tái sử dụng chung (`StatusBadge`, `EmptyState`, `ConfirmModal`) khỏi component theo nghiệp vụ (`TriageBadge`, `ScorecardPanel`, `CitationChip`).
  - `hooks/` & `utils/` — Custom hooks (`useAuth`, `useDebounce`) và helper dùng chung (`sanitizeHtml`, `formatDate`).
  - `pages/<feature>/` — Mỗi màn hình nghiệp vụ có thư mục riêng (VD: `pages/auth/`, `pages/wiki/`, `pages/rag/`, `pages/idp/`, `pages/triage/`, `pages/dashboard/`, `pages/admin/`).
- **TypeScript Strict:** Không dùng `any` tùy tiện; mọi prop và API response đều có type rõ ràng.
- **Bảo mật UI:**
  - Sanitize mọi nội dung Markdown/HTML do người dùng hoặc AI sinh ra bằng **`DOMPurify`** trước khi render.
  - Không lưu thông tin nhạy cảm thừa trong `localStorage`; xóa sạch auth state ngay khi nhận `401 AUTH_TOKEN_REVOKED`.
- **Trạng thái giao diện:** Mỗi màn hình/bảng dữ liệu bắt buộc xử lý đủ 4 trạng thái: `Loading` (skeleton/spinner), `Empty`, `Error` (hiển thị đúng `message` từ API), và `Success`.

---

## 4. UI Design System (Tham khảo Stitch + Nội dung SRS v3.0)

- **Nguồn tham khảo bố cục:** 6 màn hình tại [docs/design/stitch/README.md](design/stitch/README.md) (`01-wiki-workspace.html` → `06-company-admin.html`).
  - **Quy tắc dùng Stitch:** Chỉ lấy cảm hứng thẩm mỹ, tỷ lệ bố cục và ngôn ngữ thiết kế; **mọi nhãn tiếng Việt, luồng nghiệp vụ, nút thao tác và dữ liệu phải bám sát SRS v3.0** (VD: badge `CURRENT` / `SUPERSEDED`, 3 mức `Auto-Triage`, bảng điểm 5 tiêu chí, link tài liệu cũ + 2 lựa chọn khi upload trùng, trích dẫn `[1]..[n]`, trạng thái `STALE`).
- **Bảng màu cốt lõi (Fresh Warm Editorial — nền trắng thoáng, nhấn Terracotta + AI Teal):**
  | Token | Mã màu | Mục đích |
  |---|---|---|
  | `surface-canvas` | `#FFFFFF` | Nền vùng đọc/soạn thảo chính (thoáng, không ngả vàng đậm) |
  | `surface-sidebar` | `#F8F8F7` | Nền thanh điều hướng trái, panel phụ |
  | `surface-subtle` | `#F0F0EE` | Nền thẻ badge, khối code, bảng tiêu đề nhẹ |
  | `brand-primary` | `#C85A3F` | Nút hành động chính (Primary CTA), trạng thái active |
  | `brand-primary-hover` | `#B04B32` | Trạng thái hover của nút chính |
  | `ai-accent` | `#2B7A78` | Điểm nhấn tính năng AI (badge AI, citation chip, nút Ask AI) |
  | `text-primary` | `#1E1E1E` | Chữ tiêu đề & nội dung chính |
  | `text-secondary` | `#5C5C5C` | Chữ mô tả phụ, metadata, timestamp |
  | `border-subtle` | `#E5E5E2` | Đường viền mảnh ngăn khu vực |
- **Typography:** Font **`Be Vietnam Pro`** (hỗ trợ đầy đủ dấu tiếng Việt), cỡ chữ nội dung `14px–15px`, `line-height: 1.6` cho vùng đọc tài liệu Wiki.
- **Quy chuẩn Đồng nhất Thị giác toàn ứng dụng (Áp dụng cho mọi trang FE hiện tại & tương lai):**
  - **Thương hiệu nhất quán:** Dùng chung biểu trưng `PulseWikiLogo` (Terracotta → AI Teal) và dải nhấn chuyển sắc mảnh (`from-brand via-[#D47A5E] to-ai`) trên đỉnh thanh Header, khối Hero và các hộp thoại Modal.
  - **Chiều sâu & khoảng thở:** Ưu tiên bố cục ít card, nhiều khoảng thở (gộp nhóm chỉ số vào dải liền mạch thay vì nhiều ô tách rời); dùng nền chuyển sắc ấm có chiều sâu (`bg-auth-atmosphere` / `bg-workspace-atmosphere` / `bg-hero-editorial`) kết hợp đồ họa vector **Mạng Tri thức AI** (`AiKnowledgeGraphCanvas`), **tuyệt đối không dùng emoji làm icon**.
  - **Văn phong sản phẩm sạch:** Tuyệt đối không đưa mã công việc (`KAN-*`), phân nhóm (`Nhóm *`, `P0`, `AT-*`, `BR-*`), mã lỗi kỹ thuật (`HTTP 4xx/5xx`, tên cột DB, đường dẫn `/api/v1/...`) hay tài khoản mẫu lên giao diện người dùng cuối.
  - **Biểu mẫu & Popover chuẩn UX:** Lỗi nhập liệu hiển thị đỏ ngay dưới từng ô (kiểm tra đồng thời mọi trường); ô mật khẩu luôn có nút ẩn/hiện (`PasswordInput`); mọi popover/modal đều có nút `X` đóng trực tiếp và tự thoát khi nhấn ra ngoài màn hình hoặc bấm `Esc`.

---

## 5. Quy chuẩn Testing, Review & Đồng bộ Jira

### 5.1. Quy trình TDD & Phân tầng Test
Áp dụng chu trình **`Red → Green → Refactor`** cho mọi chức năng nghiệp vụ:
1. **Unit Test:** Nhanh, độc lập (VD: `PiiScannerService`, `QualityScorecardService`, `JwtService`, `RrfFusionService`).
2. **Contract / WebMvc Test:** Kiểm tra hợp đồng API, status code, RBAC, schema Flyway (`HealthControllerTest`, `FlywayMigrationContractTest`).
3. **Integration Test (Testcontainers):** Chạy trực tiếp trên `pgvector/pgvector:pg16` (Testcontainers `1.21.4`) để xác minh SQL Pre-filtering, `AT-01..AT-14`, Optimistic Locking, Version Superseding.
4. **AI Eval Harness (`eval/`):** Chạy kiểm định bộ câu hỏi mẫu tiếng Việt, bắt buộc **0% rò rỉ quyền/tenant** và đúng nguồn trích dẫn.

### 5.2. Checklist Review trước khi xong Task
- [ ] Không vi phạm bất kỳ quy tắc nào trong 8 Quy tắc bất biến ở [AGENTS.md](../AGENTS.md).
- [ ] Không có lỗi biên dịch, cảnh báo thừa, code chết hoặc logic lặp lại lớn (đã Refactor).
- [ ] Toàn bộ test liên quan đã chạy thực tế và PASS (bằng chứng đầu ra thực tế, không suy đoán).
- [ ] Đã cập nhật trạng thái tương ứng trên Jira `KAN` (`To Do → In Progress → Done`) và cập nhật [CURRENT_STATE.md](CURRENT_STATE.md) khi kết thúc nhóm/task lớn.
