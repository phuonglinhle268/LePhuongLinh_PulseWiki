# Kế hoạch Triển khai Đợt 2 (Wave 2 — Hoàn thiện Phần Dở dang, Hồ sơ Cá nhân & P1 — Vertical Slice) — PulseWiki AI

> **Bản kế hoạch độc lập:** Tách riêng khỏi [Wave 1 P0 MVP Plan](2026-12-14-wave1-p0-mvp-plan.md) (đã hoàn thành phần tính năng `01. KAN-5` → `50. KAN-59`). Ba task đóng gói/phát hành cuối của Đợt 1 (`KAN-60`, `KAN-61`, `KAN-62`) được dời thành **Chặng Release Cuối** sau khi hoàn tất Đợt 2.
> **Khung thời gian:** `29/12/2026` → `13/01/2027` (**15 ngày**: 12 ngày phát triển Wave 2 `29/12 → 10/01`, 3 ngày Release `11/01 → 13/01`).
> **Phương pháp triển khai:** **Vertical Slicing (BE + QA + FE từng nhóm)** theo quy trình **Agentic SDLC** (`Plan → TDD (Red) → Code (Green) → Review & Refactor → Harness Verify → Commit`).

**Goal:** Hoàn thiện trọn vẹn các chức năng còn làm dở/mock giữa Backend và Frontend, bổ sung quản lý **Hồ sơ Cá nhân** cho mọi vai trò, và triển khai các luồng **P1** trọng yếu trong [SRS-PulseWiki-AI.md](../specs/SRS-PulseWiki-AI.md) (`v3.0`) theo thứ tự ưu tiên từ cao xuống thấp trước khi bước vào chặng Release Live (`KAN-60 → KAN-62`).

**Architecture & Stack:** Modular Monolith **Java 21 + Spring Boot 3.4.5 (Gradle)** · **PostgreSQL 16 + `pgvector`** (Flyway từ `V5+`) · **ReactJS 18 + Vite 6 + TypeScript + Tailwind CSS** · **Testcontainers `1.21.4`**.

**Tài liệu tham chiếu:**
- Đặc tả nghiệp vụ: [SRS-PulseWiki-AI.md](../specs/SRS-PulseWiki-AI.md) (`v3.0`)
- Kiến trúc & DB: [ARCHITECTURE.md](../ARCHITECTURE.md)
- Hợp đồng API & mã lỗi: [API_CONTRACT.md](../API_CONTRACT.md)
- Quy chuẩn Git, Code & UI: [CONVENTIONS.md](../CONVENTIONS.md)
- Trạng thái hiện tại: [CURRENT_STATE.md](../CURRENT_STATE.md)

---

## Global Constraints (Bất biến từ Wave 1)
1. **Multi-tenant & Chống IDOR (`BR-SEC-01`):** Mọi API lấy `org_id`, `actor_id` từ `SecurityContext`; `SYSTEM_ADMIN` tuyệt đối **cấm** đọc nội dung tài liệu, phiên bản hay gọi RAG của bất kỳ công ty nào.
2. **Pre-filtering & Pre-LLM PII (`BR-M4-01`, `UC-20`):** Mọi dữ liệu xuất/log (kể cả CSV Audit Log, CSV Import error log, thông báo) tuyệt đối không chứa raw PII.
3. **Thu hồi phiên tức thì (`BR-CONS-04`):** Đổi mật khẩu, đổi vai trò/phòng ban, offboarding hoặc thu hồi phiên phải tăng `token_version + 1`.
4. **Bảo toàn dữ liệu (`BR-CONS-06`):** Hạ gói Soft-Limit và Offboarding tuyệt đối không xóa tài liệu hay tài khoản đang có.
5. **Frontend XSS & UX:** Sanitize qua `DOMPurify`, dùng hệ thống `ToastPortal` / `ErrorBanner` / `StatusBadge` thống nhất.

---

## Lộ trình 4 Nhóm Ưu tiên (Wave 2) + Chặng Release Cuối

| Thứ tự | Nhóm / Epic đề xuất | Thời gian dự kiến | Trọng tâm hoàn thiện |
|---|---|---|---|
| **Ưu tiên 1** | **Nhóm 7 (`KAN-157`): Khép kín MVP đang dở & Hồ sơ Cá nhân** | `29/12 → 31/12/2026` (3 ngày) | Nối thật Billing Tab, Chuông Thông báo, UI `document_acl`, và thêm trang/API Hồ sơ Cá nhân cho 5 vai trò |
| **Ưu tiên 2** | **Nhóm 8 (`KAN-158`): Vòng đời Nhân sự & Kiểm toán (`M1`, `M7`)** | `01/01 → 04/01/2027` (4 ngày) | Offboarding bàn giao hàng loạt, Import CSV nhân sự, luồng `JOIN_REQUEST` mã mời, Xuất `Audit Log` CSV |
| **Ưu tiên 3** | **Nhóm 9 (`KAN-159`): Nền tảng `SYSTEM_ADMIN` (`UC-02`)** | `05/01 → 07/01/2027` (3 ngày) | `SystemAdminController` + giao diện `/platform` (Quản lý Tenants, Plans, duyệt `ENTERPRISE`, Dashboard tổng hợp) |
| **Ưu tiên 4** | **Nhóm 10 (`KAN-160`): Billing Production & Soft-Limit (`M8`, `AT-12`)** | `08/01 → 10/01/2027` (3 ngày) | Add-on, Proration, `Invoices`, `GRACE_PERIOD` 7 ngày + hạ gói Soft-Limit (`AT-12`), VNPay Sandbox |
| **Chốt hạ** | **Chặng Release Cuối (`KAN-60 → KAN-62`)** | `11/01 → 13/01/2027` (3 ngày) | Review & Refactor tổng thể (`KAN-60`), `Dockerfile` & Deploy Live (`KAN-61`), Live Demo & `README.md` (`KAN-62`) |

---

### Nhóm 7 (`KAN-157` — Ưu tiên 1): Khép kín Tính năng Đang dở & Hồ sơ Cá nhân (`29/12 → 31/12/2026`)
**Mục tiêu đầu-cuối:** Xóa bỏ toàn bộ chỗ đang mock/thiếu giao diện dù Backend đã có, đồng thời cho phép mọi vai trò tự quản lý hồ sơ cá nhân.

- [x] `54. KAN-161` `[BE]` **API Hồ sơ Cá nhân & Thu hồi phiên (`ProfileController`):**
  - `GET /api/v1/profile` & `PUT /api/v1/profile`: cập nhật `fullName` (và thông tin hiển thị cá nhân an toàn, không cho tự sửa `role` / `orgId` / `departmentId`).
  - `POST /api/v1/profile/revoke-sessions`: tăng `token_version + 1` để đăng xuất mọi thiết bị khác (`BR-CONS-04`).
  - Unit & Integration test kiểm tra không thể leo thang quyền qua `PUT /api/v1/profile`.
- [x] `55. KAN-162` `[FE]` **Trang Hồ sơ Cá nhân (`/profile`) cho tất cả 5 vai trò:**
  - Tạo `ProfilePage.tsx`, `profile.api.ts`, gắn link trên menu tài khoản của `AppShell`.
  - Cho phép xem thông tin tổ chức/phòng ban/vai trò, sửa họ tên, mở modal Đổi mật khẩu, và nút "Đăng xuất khỏi tất cả thiết bị khác".
- [x] `56. KAN-163` `[FE]` **Nối thật Tab Gói cước & Hạn mức (`BillingTab.tsx` thay thế `BillingMockTab.tsx`):**
  - Tạo `billing.api.ts` & `billing.types.ts` nối với `GET /api/v1/billing/{plans,subscription,usage}` và `POST /api/v1/billing/upgrade`.
  - Hiển thị thanh tiến độ mức sử dụng thực tế (Thành viên, Phòng ban, Tài liệu, Dung lượng GB, Lượt AI) và cho phép `COMPANY_ADMIN` chuyển/nâng gói trực tiếp kèm `ToastPortal`.
- [x] `57. KAN-164` `[FE]` **Nối thật Chuông Thông báo trên `AppShell` (`NotificationController`):**
  - Tạo `notification.api.ts` nối `GET /api/v1/notifications` và `POST /api/v1/notifications/{id}/read`.
  - Hiển thị badge số thông báo chưa đọc, popover danh sách thông báo (tài liệu bị `flag`, `CONFLICT`, nhắc rà soát `NEEDS_REVIEW`), bấm vào tự đánh dấu đã đọc và điều hướng thẳng tới tài liệu/proposal liên quan.
- [x] `58. KAN-165` `[BE][FE]` **Hoàn thiện Quản lý Chia sẻ ACL (`document_acl`) trên Chi tiết Tài liệu (`UC-05`):**
  - Kiểm tra & mở rộng `PUT /api/v1/documents/{id}/acl` (nếu cần hỗ trợ đồng thời danh sách `userIds` và `departmentIds` chia sẻ thêm cho tài liệu `RESTRICTED` / `DEPARTMENT`).
  - Dựng modal/panel **Quản lý Quyền truy cập (ACL)** trên `DocumentDetailPage.tsx` cho `Doc Owner` / `Company Admin`, kèm test kiểm tra `Viewer` được cấp ACL đọc được và bị chặn khi thu hồi.

---

### Nhóm 8 (`KAN-158` — Ưu tiên 2): Vòng đời Nhân sự & Kiểm toán (`M1`, `M7`) (`01/01 → 04/01/2027`)
**Mục tiêu đầu-cuối:** Hoàn thiện toàn bộ `UC-00`, `UC-03`, `UC-21` cấp `COMPANY_ADMIN`: bàn giao tài liệu khi nhân sự nghỉ việc, nhập CSV hàng loạt, gia nhập bằng mã mời và xuất nhật ký kiểm toán.

- [x] `59. KAN-166` `[BE]` **Offboarding Bàn giao Tài liệu Hàng loạt (`UC-03`):**
  - Nâng cấp `UserManagementService` / `PATCH /api/v1/users/{id}` (hoặc `POST /api/v1/users/{id}/offboard`): khi khóa (`DEACTIVATED`) nhân sự đang là `owner_id` của tài liệu hoạt động → bắt buộc truyền `handoverToUserId` (cùng `org_id`, đang `ACTIVE`), thực hiện **Bulk Reassign `owner_id`**, thu hồi toàn bộ `document_acl` của user đó, tăng `token_version + 1` và ghi `Audit Log`.
  - Nếu user đang có tài liệu mà không truyền `handoverToUserId` → trả `400/409` kèm số lượng tài liệu cần bàn giao.
- [x] `60. KAN-167` `[DB][BE]` **Import CSV Nhân sự & Luồng `JOIN_REQUEST` Mã mời (`UC-00`, `UC-03`):**
  - Flyway `V6__wave2_join_requests_and_invite_code.sql` (và `V7__wave2_join_request_reject_reason.sql` bổ sung `reject_reason`): thêm `join_code` cho `organizations`, bảng `join_requests (id, org_id, email, full_name, status, reject_reason, reviewed_by, created_at)`.
  - `POST /api/v1/users/import-csv`: parse CSV (`fullName,email,role,departmentCode`), kiểm tra `QuotaGuardService` (`MEMBERS`), validate từng dòng và trả báo cáo dòng thành công / dòng lỗi (không lưu mật khẩu thô vào log).
  - `POST /api/v1/auth/join-request` (công khai theo `inviteCode`) + `GET/POST /api/v1/join-requests/{id}/{approve,reject}` cho `COMPANY_ADMIN` duyệt & gán phòng ban/vai trò.
- [x] `61. KAN-168` `[BE]` **Xuất `Audit Log` CSV An toàn (`UC-21`):**
  - Thêm `GET /api/v1/audit-logs/export` (`COMPANY_ADMIN` only, hỗ trợ filter ngày/action/actor giống màn hình tra cứu), trả `text/csv; charset=UTF-8` có BOM cho Excel tiếng Việt, lọc sạch mọi PII trước khi xuất và ghi nhận sự kiện `EXPORT_AUDIT_LOG`.
- [x] `62. KAN-169` `[QA]` **Test TDD Nhóm 8 (`Offboarding`, `CSV Import`, `JOIN_REQUEST`, `Audit CSV`):**
  - Kiểm chứng chặn offboard khi chưa chọn người nhận bàn giao, bàn giao đúng toàn bộ `owner_id` + thu hồi `document_acl` + `token_version`, chặn vượt trần thành viên khi Import CSV / duyệt `JOIN_REQUEST`, và kiểm tra file CSV Audit Log không rò rỉ PII.
- [x] `63. KAN-170` `[FE]` **Nâng cấp `UsersTab.tsx`, `AuditLogsTab.tsx` & Trang Xin Gia nhập (`/join`):**
  - `UsersTab.tsx`: Modal Offboarding chọn người bàn giao tài liệu; nút Import CSV nhân sự kèm bảng xem trước & kết quả từng dòng; sub-tab/danh sách Duyệt `JOIN_REQUEST` + hiển thị/tạo lại mã mời công ty.
  - `AuditLogsTab.tsx`: Nút **Xuất CSV** giữ nguyên bộ lọc hiện tại.
  - `JoinWorkspacePage.tsx` (`/join`): Cho phép nhân viên mới nhập mã mời công ty để gửi yêu cầu gia nhập (gắn link từ `LoginPage`).

---

### Nhóm 9 (`KAN-159` — Ưu tiên 3): Nền tảng `SYSTEM_ADMIN` (`UC-02`) (`05/01 → 07/01/2027`)
**Mục tiêu đầu-cuối:** Hoàn thiện vai trò thứ 5 (`SYSTEM_ADMIN`) đang bỏ trống giao diện và API, tuân thủ tuyệt đối nguyên tắc cách ly nội dung tài liệu (`BR-SEC-01`).

- [x] `64. KAN-171` `[DB][BE]` **API Quản trị Nền tảng `SystemAdminController` (`UC-02`):**
  - Flyway `V8__wave2_enterprise_requests.sql`: bảng `enterprise_requests` (yêu cầu nâng cấp `ENTERPRISE` kèm `custom_limits_jsonb`, trạng thái `PENDING / APPROVED / REJECTED`), seed gói `ENTERPRISE` và `SYSTEM_ADMIN` demo.
  - `SystemAdminController` (`/api/v1/platform/**`, khóa `@PreAuthorize("hasRole('SYSTEM_ADMIN')")`):
    - `GET /api/v1/platform/overview`: thống kê tổng hợp (số org, số user active, tổng dung lượng, tổng lượt AI — tuyệt đối không trả nội dung tài liệu).
    - `GET /api/v1/platform/tenants` & `PATCH /api/v1/platform/tenants/{orgId}/status`: xem danh sách công ty, khóa (`SUSPENDED`) hoặc mở khóa (`ACTIVE`).
    - `GET /api/v1/platform/plans` & `PUT /api/v1/platform/plans/{code}`: cấu hình hạn mức mặc định các gói.
    - `GET /api/v1/platform/enterprise-requests` & `POST .../{approve,reject}`: duyệt yêu cầu `ENTERPRISE` với `custom_limits_jsonb`.
  - Thêm `POST /api/v1/billing/enterprise-request` cho `COMPANY_ADMIN` gửi yêu cầu gói `ENTERPRISE`.
- [x] `65. KAN-172` `[QA]` **Test TDD & Bảo mật `SYSTEM_ADMIN` (`BR-SEC-01`):**
  - Kiểm chứng `COMPANY_ADMIN` / `DOC_OWNER` gọi `/api/v1/platform/**` bị chặn `403`.
  - Kiểm chứng `SYSTEM_ADMIN` gọi bất kỳ API tài liệu/IDP/RAG/Audit nội bộ nào đều bị chặn `403`.
  - Kiểm chứng khóa Tenant `SUSPENDED` thì user thuộc Tenant đó lập tức bị chặn đăng nhập/refresh/gọi API.
- [ ] `66. KAN-173` `[FE]` **Giao diện Quản trị Nền tảng `/platform` cho `SYSTEM_ADMIN`:**
  - Tạo `PlatformAdminPage.tsx` (`/platform`) gồm 3 Tab: Tổng quan & Tenants (khóa/mở công ty), Cấu hình Gói cước chuẩn, và Duyệt Yêu cầu `ENTERPRISE` (nhập JSON/form hạn mức tùy chỉnh).
  - Cập nhật `App.tsx` & `AppShell.tsx`: khi `SYSTEM_ADMIN` đăng nhập sẽ điều hướng mặc định về `/platform` và ẩn các menu tài liệu/RAG của công ty.

---

### Nhóm 10 (`KAN-160` — Ưu tiên 4): Billing Production, Grace Period & VNPay (`M8` — `UC-23`, `UC-24`, `AT-12`) (`08/01 → 10/01/2027`)
**Mục tiêu đầu-cuối:** Đưa Billing từ chế độ mock sang vòng đời thuê bao đầy đủ đúng đặc tả `AT-12`.

- [ ] `67. KAN-174` `[DB][BE]` **Add-on, Proration, `Invoices` & `GRACE_PERIOD` / Soft-Limit (`AT-12`):**
  - Flyway `V7__wave2_billing_invoices_and_grace_period.sql`: bảng `invoices`, các cột `grace_period_ends_at`, `soft_limited` cho `subscriptions`, và `addons_jsonb` (lưu `+20 thành viên`, `+1.000 AI`, `+1 TB`).
  - `BillingService`: tính bù Proration khi nâng gói giữa kỳ, mua Add-on độc lập, sinh `Invoice` cho mỗi giao dịch thành công.
  - `SubscriptionLifecycleJob` (`@Scheduled`): quá hạn thanh toán → chuyển `GRACE_PERIOD` 7 ngày + gửi `Notification` cho `COMPANY_ADMIN`; hết 7 ngày → tự hạ về `FREE` bật cờ `soft_limited = true` (**không xóa bất kỳ tài liệu/user nào**).
  - Cập nhật `QuotaGuardService` & `DocumentService`: khi `soft_limited = true`, chặn tạo tài liệu mới, chặn tải lên/mời thêm thành viên, cho phép đọc/tra cứu/xóa bớt để giải phóng dung lượng.
- [ ] `68. KAN-175` `[BE]` **Tích hợp Thanh toán VNPay Sandbox (`PaymentController`):**
  - `POST /api/v1/billing/checkout`: tạo giao dịch `PENDING` + sinh URL thanh toán VNPay Sandbox (ký HMAC-SHA512 với `vnp_HashSecret`, có fallback chế độ sandbox local nếu chưa cấu hình key thật).
  - `GET /api/v1/billing/vnpay-return` & `POST /api/v1/billing/vnpay-ipn`: xác thực chữ ký HMAC-SHA512, xử lý idempotent, kích hoạt gói/Add-on, tắt `soft_limited`, sinh `Invoice` và ghi `Audit Log`.
- [ ] `69. KAN-176` `[QA]` **Test TDD `AT-12` (Grace Period 7 ngày & Soft-Limit) + VNPay Checksum:**
  - `At12GracePeriodAndSoftLimitIntegrationTest`: gói `PRO` có 25 người & 300 tài liệu quá hạn 8 ngày → hạ về `FREE` `soft_limited = true`, 25 người & 300 tài liệu vẫn còn nguyên và đọc được, nhưng tạo tài liệu mới / mời thêm người thứ 26 bị chặn `429 QUOTA_EXCEEDED`, nâng gói lại thành công thì mở khóa.
  - Unit test xác thực chữ ký VNPay HMAC-SHA512 & chống replay/sai số tiền.
- [ ] `70. KAN-177` `[FE]` **Nâng cấp `BillingTab.tsx` (Add-on, Hóa đơn `Invoices`, Banner `GRACE_PERIOD` / `SOFT_LIMIT` & Checkout):**
  - Thêm khu vực mua Add-on (`+20 thành viên`, `+1.000 AI`, `+1 TB`), bảng Lịch sử Hóa đơn (`Invoices`), nút gửi yêu cầu gói `ENTERPRISE`, và banner cảnh báo toàn cục khi tổ chức đang ở `GRACE_PERIOD` hoặc `SOFT_LIMIT`.

---

### Chặng Release Cuối (Dời từ Đợt 1 — `11/01 → 13/01/2027`)
- [ ] `51. KAN-60` `[BE][FE]` **Review & Refactor tổng thể codebase** (bao gồm cả Wave 1 + Wave 2: bảo mật, log sạch PII, tối ưu, chạy lại toàn bộ Testcontainers + `eval/run_eval_harness.py`).
- [ ] `52. KAN-61` `[DevOps]` **Hoàn thiện `backend/Dockerfile` & `.github/workflows/deploy.yml`** triển khai Live.
- [ ] `53. KAN-62` `[DevOps]` **Kiểm thử bản Live Demo & hoàn thiện `README.md`** hướng dẫn chạy/demo.
