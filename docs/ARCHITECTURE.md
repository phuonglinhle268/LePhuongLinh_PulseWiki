# Kiến trúc Hệ thống — PulseWiki AI

> Tài liệu mô tả kiến trúc kỹ thuật, mô hình dữ liệu và các vòng lặp AI cốt lõi của **PulseWiki AI** (đồng bộ với [SRS-PulseWiki-AI.md](specs/SRS-PulseWiki-AI.md) `v3.0`).

---

## 1. Kiến trúc Tổng thể

PulseWiki AI được thiết kế theo mô hình **Modular Monolith** (1 ứng dụng Backend Spring Boot chia 8 module độc lập theo domain) kết hợp **Single-Database PostgreSQL 16 + `pgvector`**:

```mermaid
flowchart LR
    FE["Frontend\nReactJS + Vite + TS\nTailwind CSS"] -->|REST JSON / JWT| BE["Backend Modular Monolith\nJava 21 + Spring Boot 3 (Gradle)"]
    BE -->|SQL + FTS + pgvector| DB[("PostgreSQL 16\n+ pgvector + pg_trgm")]
    BE -->|Local Pre-LLM PII\n& File Storage| FS[("Local / S3 Storage\nUUID Keys")]
    BE -->|Masked Text / Embedding\n(Outside DB TX)| AI["Cloud AI\nGemini API + Cohere Rerank"]
```

### Lý do chọn kiến trúc này
- **Single-Database (`PostgreSQL 16 + pgvector`):** Gộp dữ liệu quan hệ, quyền truy cập (`documents`, `user_departments`, `document_acl`), Full-Text Search (`tsvector 'simple'`) và Vector Search (`vector(768)` + `HNSW`) trong cùng một DB → **Pre-filtering quyền truy cập thực hiện trực tiếp trong 1 câu SQL `WHERE`**, loại bỏ hoàn toàn rủi ro lệch dữ liệu đồng bộ giữa SQL DB và Vector DB rời.
- **Modular Monolith:** Dễ triển khai, dễ debug, dễ test trọn luồng bằng Testcontainers, đồng thời giữ ranh giới module rõ ràng để có thể tách dịch vụ khi mở rộng.

---

## 2. Cấu trúc Monorepo & 8 Module Backend

```text
D:\AI_Driven_Project
├── AGENTS.md                  # Luật bất biến & bản đồ Context (cố định)
├── docker-compose.yml         # PostgreSQL 16 + pgvector local
├── .github/workflows/         # ci.yml (BE/FE/Eval) & deploy.yml (Docker build)
├── backend/                   # Java 21 + Spring Boot 3.4.5 + Gradle Wrapper 9.9.4
│   └── src/main/java/com/pulsewiki/
│       ├── common/            # SecurityConfig, JWT Filter, GlobalExceptionHandler, Health, DTO dùng chung
│       ├── auth/              # Multi-tenant Org, Fixed Departments, Users, RBAC, Token Revocation (M1)
│       ├── document/          # Wiki & Light DMS, Versioning (CURRENT/SUPERSEDED), ACL, Soft Delete (M2)
│       ├── idp/               # Smart Upload, Magic Bytes, SHA-256, Local PII, OCR, Auto-Metadata, Match (M3)
│       ├── rag/               # Pre-filtered Hybrid Search (FTS + pgvector), RRF, Rerank, Citations, Fallback (M4)
│       ├── quality/           # 5-Criteria Scorecard, Auto-Triage, Change Proposal, Knowledge Gap, Alerts (M5/M6)
│       ├── audit/             # Append-only Audit Logs & Zero-PII Security Trail (M7)
│       └── billing/           # Mock Plans (GB/TB), Subscriptions & QuotaGuard (M8)
├── frontend/                  # ReactJS 18 + Vite 6 + TypeScript + Tailwind CSS
├── eval/                      # AI Eval Harness (rag_eval_dataset.json, run_eval_harness.py)
└── docs/                      # ARCHITECTURE.md, API_CONTRACT.md, CONVENTIONS.md, CURRENT_STATE.md, specs/, plans/, design/
```

### Quy tắc ranh giới Module
- Giao tiếp giữa các module **chỉ đi qua `Service` và DTO công khai** (không inject chéo `Repository` của module khác).
- Ngoại lệ duy nhất được cho phép: `rag.HybridSearchRepository` dùng Native SQL `JOIN` giữa `document_chunks`, `documents`, `document_versions`, `user_departments`, `document_acl` để đảm bảo Pre-filtering quyền truy cập trong cùng 1 truy vấn.

---

## 3. Quy ước Dữ liệu & Thiết kế Cơ sở dữ liệu (PostgreSQL 16 + `pgvector`)

### 3.1. Chuẩn Schema & Kiểu dữ liệu DB
- **Khóa chính:** `UUID` sinh mặc định bằng `gen_random_uuid()` (`pgcrypto`).
- **Thời gian:** Mọi cột thời điểm dùng `TIMESTAMPTZ` (lưu UTC trong DB; JVM backend chạy cố định `-Duser.timezone=Asia/Ho_Chi_Minh`). Ngày hiệu lực/hết hạn nghiệp vụ dùng `DATE`.
- **Tên bảng & cột:** `snake_case`, tên bảng số nhiều (`organizations`, `document_versions`, `audit_logs`).
- **Trường cấu trúc linh hoạt:** `JSONB` với hậu tố `_jsonb` (`settings_jsonb`, `tags_jsonb`, `quality_scorecard_jsonb`, `pii_flags_jsonb`, `metadata_jsonb`).
- **Xóa mềm (Soft Delete):** Bảng nghiệp vụ (`departments`, `documents`) dùng `deleted_at TIMESTAMPTZ`. Truy vấn thông thường luôn lọc `deleted_at IS NULL`.
- **Optimistic Locking:** `documents.lock_version` và `change_proposals.lock_version` (tăng mỗi lần cập nhật; xung đột trả HTTP `409 Conflict`).
- **Full-Text Search tiếng Việt:** Cột `document_chunks.tsv_content` sinh tự động bằng `to_tsvector('simple', coalesce(section_title, '') || ' ' || coalesce(content, ''))` + chỉ mục `GIN` (`idx_chunks_tsv_gin`).
- **Vector Embedding:** `vector(768)` + chỉ mục `HNSW (vector_cosine_ops)` trên `document_chunks.embedding` và `knowledge_gaps.question_embedding`.

### 3.2. Danh mục 14 Bảng P0 (Flyway `V1__init_schema.sql`)
1. `plans` — Danh mục gói cước (`FREE 10GB`, `PRO 500GB`, `BUSINESS 2TB`).
2. `organizations` — Root đa tổ chức (`slug`, `workspace_type`, `join_code`, `status`, `ai_used_count`, `storage_used_mb`, `settings_jsonb`).
3. `subscriptions` — Gói cước & hạn mức đang hoạt động của từng tổ chức.
4. `departments` — Danh mục phòng ban cố định thuộc `org_id`.
5. `users` — Tài khoản 2 tầng vai trò + `token_version` (thu hồi phiên tức thì) + `failed_login_attempts` / `locked_until`.
6. `user_departments` — Quan hệ N:M nhân sự – phòng ban.
7. `documents` — Metadata tài liệu, `status`, `security_level`, `ai_indexable`, `index_status`, `lock_version`, `current_version_id`.
8. `document_acl` — Chia sẻ tường minh theo `USER` hoặc `DEPARTMENT` cho tài liệu `RESTRICTED` / liên phòng ban.
9. `document_versions` — Lịch sử phiên bản (`version_number`, `version_label`, `version_status`, `triage_level`, `quality_scorecard_jsonb`, `content_hash`, `file_storage_key`).
10. `document_chunks` — Đoạn trích phục vụ Hybrid Search (`tsv_content` + `embedding`).
11. `change_proposals` — Đề xuất cập nhật/xung đột gắn `base_version_id` (chống nền cũ `STALE`).
12. `knowledge_gaps` — Câu hỏi AI chưa trả lời được, gom nhóm theo cosine `>= 0.85`.
13. `notifications` — Thông báo nhắc rà soát, xung đột, gắn cờ, FYI Auto-Approve.
14. `audit_logs` — Nhật ký bảo mật chỉ ghi thêm (append-only), tuyệt đối không chứa raw PII.

### 3.3. Bộ Enum Cốt lõi (Phải khớp 100% giữa DB, BE, FE)
| Nhóm | Giá trị hợp lệ |
|---|---|
| `role` | `SYSTEM_ADMIN`, `COMPANY_ADMIN`, `DOC_OWNER`, `EDITOR`, `VIEWER` |
| `user.status` | `ACTIVE`, `DEACTIVATED`, `PENDING_APPROVAL` |
| `organization.status` | `ACTIVE`, `SUSPENDED` |
| `document.doc_type` | `SOP`, `POLICY`, `CONTRACT`, `MEETING_NOTE`, `DECISION`, `ANNOUNCEMENT`, `SCHEDULE`, `OTHER` |
| `document.status` | `DRAFT`, `SCHEDULED`, `VERIFIED`, `NEEDS_REVIEW`, `CONFLICT`, `ARCHIVED`, `DELETED` |
| `document.security_level` | `PUBLIC_ORG`, `DEPARTMENT`, `RESTRICTED` |
| `document.index_status` | `PENDING`, `INDEXED`, `FAILED`, `SKIPPED` |
| `document_version.version_status` | `DRAFT`, `CURRENT`, `SUPERSEDED` |
| `document_version.triage_level` | `AUTO_APPROVE`, `QUICK_REVIEW`, `STRICT_REVIEW` |
| `change_proposal.status` | `PENDING`, `APPROVED`, `REJECTED`, `STALE`, `CANCELLED` |
| `knowledge_gap.status` | `OPEN`, `RESOLVED`, `DISMISSED` |
| `pii_policy` | `BLOCK`, `MASK_BEFORE_AI`, `RESTRICTED_NO_AI` |

---

## 4. Các Vòng lặp AI & Tính nhất quán Dữ liệu

### 4.1. Permission-Aware Hybrid RAG Loop (`rag/`)
```text
JWT SecurityContext (org_id, user_id, role, department_ids)
  → 1. SQL Pre-filtering (BẮT BUỘC):
       org_id = :orgId
       AND deleted_at IS NULL
       AND status IN ('VERIFIED', 'NEEDS_REVIEW', 'CONFLICT')
       AND ai_indexable = TRUE AND index_status = 'INDEXED'
       AND version_status = 'CURRENT'
       AND (effective_date IS NULL OR effective_date <= CURRENT_DATE)
       AND (expiry_date IS NULL OR expiry_date >= CURRENT_DATE)
       AND (security_level = 'PUBLIC_ORG'
            OR (security_level = 'DEPARTMENT' AND department_id = ANY(:deptIds))
            OR EXISTS (SELECT 1 FROM document_acl ...))
  → 2. Parallel Retrieval: Top-20 FTS (ts_rank_cd) + Top-20 pgvector (<=>)
  → 3. RRF Fusion (k = 60) → Top-10 candidates
  → 4. Rerank (Cohere Multilingual, ngưỡng >= 0.45) → Top-5 chunks
  → 5. Nếu < ngưỡng → Không bịa, trả thông báo thiếu nguồn & ghi Knowledge Gap
  → 6. Isolated LLM Prompt (<document_context> chống Prompt Injection, ép citation [1]..[n])
  → 7. Output PII Filter → Trả câu trả lời + citations (hoặc Fallback FTS nếu AI lỗi/hết quota)
```

### 4.2. Smart Upload, Version Superseding & Auto-Triage Loop (`idp/` + `quality/`)
```text
Upload File (<= 10MB)
  → 1. Kiểm tra Magic Bytes + tính SHA-256 + QuotaGuard (storage & doc count)
  → 2. Trích xuất văn bản cục bộ (PDFBox/POI); ảnh scan không nhạy cảm → Cloud OCR
  → 3. Local Pre-LLM PiiScannerService (Regex CCCD, SĐT, STK, lương/payslip):
       - BLOCK → từ chối HTTP 422
       - MASK_BEFORE_AI → che mờ [REDACTED_*] trước khi gọi AI
       - RESTRICTED_NO_AI → lưu RESTRICTED + ai_indexable = false
  → 4. Kiểm tra trùng lặp / tài liệu đã tồn tại (SHA-256 hoặc tiêu đề/cosine >= 0.88):
       → Hiển thị link tài liệu cũ + 2 lựa chọn:
         (a) Cập nhật phiên bản mới (v1.0 → SUPERSEDED, v2.0 → CURRENT — KHÔNG XÓA bản cũ)
         (b) Lưu thành tài liệu mới độc lập
  → 5. Chấm điểm 5 tiêu chí (Quality Scorecard): Metadata, Độ sạch PII, Không trùng/xung đột, Cấu trúc, Phạm vi chia sẻ
  → 6. Phân luồng Auto-Triage:
       - AUTO_APPROVE (5/5, nội dung rủi ro thấp) → xuất bản ngay + nút 1-Click Rollback cho Doc Owner
       - QUICK_REVIEW (4/5, không có cờ PII/xung đột) → duyệt nhanh / Batch Approve
       - STRICT_REVIEW (có PII/xung đột/chính sách nhạy cảm) → bắt buộc Doc Owner rà soát kỹ
```

### 4.3. Tách Transaction khỏi Gọi HTTP AI (`BR-CONS-01`)
Tuyệt đối **không giữ kết nối DB Transaction** trong lúc gọi Gemini/Cohere HTTP API:
- **`TX1` (ngắn):** Lưu/cập nhật `documents` & `document_versions` với `index_status = 'PENDING'`, commit ngay.
- **Outside TX (Async/Worker):** Chạy PII Masking → Chunking → gọi Gemini Embedding API.
- **`TX2` (ngắn):** Xóa chunks cũ của bản `SUPERSEDED`, chèn chunks mới của bản `CURRENT`, cập nhật `index_status = 'INDEXED'` (hoặc `'FAILED'` kèm nút `Retry Indexing` trên UI nếu lỗi mạng/quota).

---

## 5. Ranh giới Bảo mật & Đánh giá (Security & Harness)
- **Tách biệt Tenant:** `org_id` và `actor_id` luôn trích từ `SecurityContext` đã xác thực JWT + đối chiếu `users.token_version` & `organizations.status = 'ACTIVE'`.
- **System Admin Isolation:** `SYSTEM_ADMIN` chỉ thao tác bảng `plans`, `organizations`, `subscriptions`, chỉ số tổng hợp — bị chặn hoàn toàn ở mọi endpoint `/documents/**` và `/rag/**`.
- **Eval Harness (`eval/`):** Bộ test tự động (`rag_eval_dataset.json` + `run_eval_harness.py`) bắt buộc đạt **0% rò rỉ tài liệu khác tổ chức / khác phòng ban / `RESTRICTED` / bản `SUPERSEDED`** và đảm bảo câu trả lời có trích dẫn nguồn hợp lệ.
