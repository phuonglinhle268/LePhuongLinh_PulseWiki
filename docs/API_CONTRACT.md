# Hợp đồng API & Dữ liệu — PulseWiki AI

> Tài liệu chuẩn hóa giao tiếp giữa **Backend (`backend/`)** và **Frontend (`frontend/`)**. Mọi endpoint mới phải tuân thủ tuyệt đối các quy ước dưới đây trước khi code và review.

---

## 1. Quy ước Đặt tên Endpoint & HTTP Methods

- **Base path:** `/api/v1`
- **Tài nguyên (Resource):** Danh từ số nhiều, `kebab-case`, viết thường (VD: `/api/v1/documents`, `/api/v1/change-proposals`, `/api/v1/knowledge-gaps`, `/api/v1/audit-logs`).
- **Hành động nghiệp vụ đặc thù (Sub-resource action):** Dùng `POST` hoặc `PATCH` ở cuối đường dẫn tài nguyên:
  - `POST /api/v1/documents/{id}/verify`
  - `POST /api/v1/documents/{id}/rollback`
  - `POST /api/v1/documents/{id}/retry-index`
  - `POST /api/v1/change-proposals/{id}/approve`
  - `POST /api/v1/change-proposals/{id}/reject`
  - `POST /api/v1/rag/ask`
- **Quy tắc đa tổ chức (`BR-SEC-01`):** **KHÔNG** truyền `orgId` qua path/query/body của endpoint nghiệp vụ. Backend tự lấy `orgId` từ JWT `SecurityContext`. (Ngoại lệ duy nhất: endpoint quản trị nền tảng `/api/v1/platform/organizations/{orgId}` dành riêng cho `SYSTEM_ADMIN`.)

| Method | Mục đích | Mã thành công chuẩn |
|---|---|---|
| `GET` | Lấy danh sách / chi tiết (không thay đổi dữ liệu) | `200 OK` |
| `POST` | Tạo tài nguyên mới hoặc kích hoạt tác vụ (upload, ask RAG, approve) | `201 Created` (tạo mới) / `200 OK` (tác vụ trả kết quả) / `202 Accepted` (tác vụ nền) |
| `PUT` | Thay thế cấu hình / cập nhật đầy đủ | `200 OK` |
| `PATCH` | Cập nhật một phần (trạng thái, vai trò, metadata) | `200 OK` |
| `DELETE` | Xóa mềm tài nguyên (soft delete) | `204 No Content` hoặc `200 OK` |

---

## 2. Headers Chuẩn

- `Authorization: Bearer <access_token>` — Bắt buộc với mọi endpoint trừ `/api/v1/health` và `/api/v1/auth/**` (login, refresh, register-workspace, join-request).
- `Content-Type: application/json; charset=UTF-8` — Cho mọi request/response JSON.
- `Content-Type: multipart/form-data` — Cho upload file tài liệu (`file` + metadata JSON).
- `X-Request-Id` (tùy chọn) — UUID hỗ trợ truy vết lỗi giữa FE và BE logs.

---

## 3. Cấu trúc JSON Response Chuẩn

### 3.1. Thành công — Đối tượng đơn (Single Resource)
Trả trực tiếp object DTO (gọn, rõ, khớp với `HealthController` hiện tại):
```json
{
  "id": "66666666-6666-6666-6666-666666666601",
  "title": "Quy trình Hoàn ứng & Thanh toán Công tác phí",
  "status": "VERIFIED",
  "versionLabel": "v2.0",
  "lockVersion": 1,
  "updatedAt": "2026-12-14T16:30:00Z"
}
```

### 3.2. Thành công — Danh sách có phân trang (Paginated List)
Query params chuẩn: `?page=0&size=20&sort=updatedAt,desc` (`page` bắt đầu từ `0`, `size` mặc định `20`, tối đa `100`):
```json
{
  "items": [ ... ],
  "page": 0,
  "size": 20,
  "totalElements": 42,
  "totalPages": 3
}
```

### 3.3. Lỗi thống nhất (`GlobalExceptionHandler`)
Mọi lỗi `4xx` / `5xx` phải trả về đúng 1 định dạng duy nhất:
```json
{
  "timestamp": "2026-12-14T16:30:00Z",
  "status": 409,
  "error": "DOC_LOCK_CONFLICT",
  "message": "Tài liệu đã được người khác cập nhật. Vui lòng tải lại phiên bản mới nhất.",
  "details": {
    "currentLockVersion": 3
  }
}
```
- `timestamp`: ISO-8601 UTC (`Instant.now().toString()`).
- `status`: Mã HTTP số nguyên.
- `error`: Mã lỗi nghiệp vụ cố định (`UPPER_SNAKE_CASE`) để Frontend bắt logic (redirect, hiện modal xác nhận, mở form nâng cấp gói...).
- `message`: Thông báo tiếng Việt rõ ràng, an toàn (tuyệt đối không lộ stack trace, SQL, hay raw PII).
- `details` *(tùy chọn)*: Mảng lỗi từng field (khi `VALIDATION_ERROR`) hoặc object ngữ cảnh (VD: link tài liệu trùng, hạn mức hiện tại).

---

## 4. Bảng Mã HTTP & Mã Lỗi Nghiệp vụ Chuẩn (`error`)

| HTTP | Mã `error` chuẩn | Ý nghĩa & Cách FE xử lý |
|---|---|---|
| `400` | `VALIDATION_ERROR` | Dữ liệu đầu vào sai định dạng/thiếu field bắt buộc (`details` liệt kê từng field). |
| `400` | `BAD_REQUEST` | Tham số hoặc trạng thái chuyển đổi không hợp lệ. |
| `401` | `AUTH_INVALID_CREDENTIALS` | Sai email hoặc mật khẩu khi đăng nhập. |
| `401` | `AUTH_TOKEN_EXPIRED` | Access token hết hạn → FE tự gọi `/api/v1/auth/refresh`. |
| `401` | `AUTH_TOKEN_REVOKED` | `token_version` thay đổi hoặc tài khoản bị vô hiệu hóa → FE xóa token & đưa về trang Login. |
| `403` | `AUTH_FORBIDDEN` | Không đủ vai trò (RBAC) hoặc không có quyền đọc tài liệu/phòng ban. |
| `403` | `AUTH_ACCOUNT_LOCKED` | Nhập sai mật khẩu 5 lần, bị khóa tạm 15 phút (`details.lockedUntil`). |
| `403` | `ORG_SUSPENDED` | Không gian công ty đang bị tạm ngưng hoạt động. |
| `403` | `FEATURE_NOT_IN_PLAN` | Tính năng yêu cầu gói cao hơn (`PRO` / `BUSINESS`). |
| `404` | `RESOURCE_NOT_FOUND` | Không tìm thấy tài nguyên (hoặc thuộc org khác — **luôn trả `404`, không lộ sự tồn tại** để chống IDOR). |
| `409` | `RESOURCE_ALREADY_EXISTS` | Trùng email, slug tổ chức, tên phòng ban trong cùng công ty. |
| `409` | `DOC_LOCK_CONFLICT` | Xung đột Optimistic Locking (`lockVersion` cũ hơn DB) → FE gợi ý tải lại. |
| `409` | `PROPOSAL_STALE` | Proposal tạo trên `baseVersionId` đã cũ (tài liệu gốc vừa cập nhật) → khóa nút Approve. |
| `409` | `DEPARTMENT_HAS_ACTIVE_DOCS` | Không thể xóa phòng ban đang chứa tài liệu hoạt động. |
| `413` | `FILE_TOO_LARGE` | File upload vượt giới hạn `10MB`. |
| `415` | `UNSUPPORTED_FILE_TYPE` | Magic Bytes không khớp định dạng cho phép (PDF, DOCX, TXT, MD, PNG/JPG scan). |
| `422` | `PII_BLOCKED` | Chính sách công ty là `BLOCK` và phát hiện PII/bảng lương nhạy cảm (`details.piiFlags`, **không** trả nội dung gốc). |
| `429` | `QUOTA_EXCEEDED` | Vượt hạn mức thành viên / tài liệu / dung lượng / lượt AI của gói hiện tại (`details.quotaType`, `limit`, `used`). |
| `429` | `RATE_LIMIT_EXCEEDED` | Gửi quá nhiều yêu cầu trong thời gian ngắn. |
| `500` | `INTERNAL_SERVER_ERROR` | Lỗi hệ thống không mong muốn (log nội bộ, không trả stack trace ra client). |
| `503` | `AI_SERVICE_UNAVAILABLE` | Dịch vụ AI tạm thời gián đoạn (endpoint RAG ưu tiên trả `200` kèm `fallbackMode: "FTS"` thay vì lỗi trắng). |

---

## 5. Quy ước Định dạng Dữ liệu Trao đổi (JSON ↔ DB)

| Loại dữ liệu | Trong JSON (API) | Trong PostgreSQL (DB) | Ví dụ |
|---|---|---|---|
| Tên trường | `camelCase` | `snake_case` | `securityLevel` ↔ `security_level` |
| Định danh | `UUID` dạng chuỗi 36 ký tự | `UUID` | `"66666666-6666-6666-6666-666666666601"` |
| Thời điểm | ISO-8601 UTC (`Instant`) | `TIMESTAMPTZ` | `"2026-12-14T16:30:00Z"` (FE hiển thị `Asia/Ho_Chi_Minh`) |
| Ngày nghiệp vụ | ISO-8601 `YYYY-MM-DD` | `DATE` | `"2026-12-01"` |
| Enum | `UPPER_SNAKE_CASE` | `VARCHAR` + `CHECK` | `"PUBLIC_ORG"`, `"QUICK_REVIEW"`, `"SUPERSEDED"` |
| Tiền tệ (VNĐ) | Số nguyên `INTEGER` (không thập phân) | `INTEGER` | `590000` |
| Dung lượng | `storageUsedMb` (MB) / `maxStorageGb` (GB) | `INTEGER` | `145` MB / `500` GB / `2048` GB (2 TB) |
| Chuỗi rỗng / Null | Trường tùy chọn không có giá trị trả `null` (tránh trộn `""` và `null`) | `NULL` | `expiryDate: null` |

---

## 6. Nhóm Endpoint Cốt lõi P0 (Tham chiếu nhanh theo Module)

- **Health & Auth (`M1`):** `/api/v1/health`, `/api/v1/auth/{login,refresh,change-password,register-workspace,join-requests}`, `/api/v1/departments/**`, `/api/v1/users/**`, `/api/v1/orgs/settings`.
- **Documents & Versioning (`M2`):** `/api/v1/documents/**`, `/api/v1/documents/{id}/versions`, `/api/v1/documents/{id}/acl`, `/api/v1/documents/{id}/{verify,archive,restore,rollback,flag}`.
- **Smart Upload / IDP (`M3`):** `POST /api/v1/idp/analyze`, `POST /api/v1/idp/commit` (hỗ trợ 2 lựa chọn: `UPDATE_VERSION` / `CREATE_NEW`).
- **AI RAG (`M4`):** `POST /api/v1/rag/ask` (trả `answer`, `citations[]`, `fallbackMode`, `knowledgeGapId`).
- **Quality & Triage (`M5/M6`):** `/api/v1/triage/queue`, `POST /api/v1/triage/batch-approve`, `/api/v1/change-proposals/**`, `/api/v1/knowledge-gaps/**`, `/api/v1/notifications/**`, `GET /api/v1/dashboard/health`.
- **Audit & Billing (`M7/M8`):** `GET /api/v1/audit-logs`, `GET /api/v1/billing/{plans,subscription,usage}`.
