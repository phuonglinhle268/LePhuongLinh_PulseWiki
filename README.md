# PulseWiki AI

**Nền tảng Wiki & Quản trị Tri thức Nội bộ Tích hợp AI cho Doanh nghiệp** (Multi-tenant Hybrid Wiki + Light DMS).

## Cấu trúc dự án

```text
.
├── AGENTS.md                 # Ngữ cảnh & quy tắc bắt buộc cho Coding/Review Agent
├── docker-compose.yml        # PostgreSQL 16 + pgvector chạy cục bộ
├── .github/workflows/        # CI/CD (ci.yml & deploy.yml)
├── docs/
│   ├── specs/                # SRS v3.0 (Markdown + Word) — Nguồn chân lý (Spec-driven)
│   ├── overview/             # Tài liệu tổng quan dự án
│   └── plans/                # Kế hoạch triển khai Wave 1 (P0 Core MVP)
├── backend/                  # Java 21 + Spring Boot 3 Modular Monolith
├── frontend/                 # ReactJS + Vite + TypeScript + Tailwind CSS
└── eval/                     # AI Eval Harness (đo độ đúng trích dẫn & 0% rò rỉ quyền)
```

## Điểm nhấn kỹ thuật & AI
- **Permission-aware Hybrid RAG:** Tìm kiếm lai (`Full-Text + pgvector + RRF + Cohere Rerank`) lọc quyền cứng ngay trong SQL `WHERE` trước khi đưa vào LLM, kèm trích dẫn trang/đoạn gốc & Fallback Keyword an toàn.
- **Pre-LLM PII Defense:** Quét & che mờ dữ liệu nhạy cảm/bảng lương cục bộ tại Backend Java trước khi gửi ra API AI bên ngoài.
- **Version Superseding (`CURRENT / SUPERSEDED`):** Upload lại tài liệu đã cập nhật không xóa bản cũ, giữ nguyên lịch sử và chỉ đưa bản `CURRENT` vào RAG.
- **Auto-Triage 5 tiêu chí & Change Proposal:** Phân luồng 3 mức duyệt (`AUTO_APPROVE` / `QUICK_REVIEW` / `STRICT_REVIEW`) + phát hiện mâu thuẫn quy định dạng Diff có `Doc Owner` duyệt.

## Hướng dẫn chạy cục bộ

1. Sao chép tệp cấu hình mẫu:
   ```bash
   cp .env.example .env
   ```
2. Khởi chạy PostgreSQL 16 + `pgvector`:
   ```bash
   docker compose up -d
   ```
3. Chạy Backend (Java 21+ / Gradle Wrapper):
   ```bash
   cd backend
   ./gradlew bootRun
   ```
4. Chạy Frontend (Node.js 20+):
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
5. Kiểm tra sức khỏe hệ thống:
   - Backend Health: `http://localhost:8080/api/v1/health`
   - Frontend App: `http://localhost:5173`
