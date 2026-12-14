# Tài Liệu Tổng Quan Sơ Khảo Dự Án (Project Overview Draft)

> **Tên dự án (tạm đặt):** **PulseWiki AI** — Nền tảng Wiki & Quản trị Tri thức Nội bộ Tích hợp AI cho Doanh nghiệp  
> **Phiên bản tài liệu:** v0.3 — Đã tối ưu kiến trúc gọn nhẹ, dễ kiểm soát  
> **Hình thức triển khai:** Dự án cá nhân  
> **Thời gian dự kiến:** `10/12/2026` – `13/01/2027` (**25 ngày làm việc**, trừ Thứ 7 & Chủ nhật; có dự phòng 1 ngày nghỉ Tết Dương lịch `01/01/2027`)

---

## 1. Giới thiệu tổng quan

### 1.1. Mô tả ngắn gọn
**PulseWiki AI** là nền tảng wiki và quản trị tri thức nội bộ dành cho các công ty, tổ chức, kết hợp **tìm kiếm – hỏi đáp AI có kiểm soát phân quyền** với **tự động hóa xử lý tài liệu và quản trị chất lượng tri thức**. Khác với các công cụ wiki truyền thống (như Lark Wiki hay Microsoft Wiki) vốn thiên về lưu trữ thụ động, hệ thống chủ động hỗ trợ phân loại tài liệu khi nạp vào, phát hiện thông tin lỗi thời/mâu thuẫn và duy trì độ tin cậy của tri thức thông qua cơ chế **AI đề xuất – Con người phê duyệt (Human-in-the-loop)**.

### 1.2. Mục tiêu dự án mang lại cho tổ chức & người dùng
- **Tra cứu nhanh, chính xác và có căn cứ:** Nhân viên hỏi bằng ngôn ngữ tự nhiên và nhận câu trả lời kèm trích dẫn đúng trang, đúng đoạn tài liệu gốc, hiển thị rõ mức độ tin cậy của nguồn.
- **Đảm bảo an toàn phân quyền dữ liệu:** Người dùng chỉ tìm thấy và nhận câu trả lời AI từ những tài liệu họ có quyền truy cập; dữ liệu nhạy cảm được nhận diện và gắn nhãn bảo mật ngay từ lúc nạp.
- **Giảm gánh nặng nhập liệu thủ công:** Tự động trích xuất nội dung (kể cả file scan/PDF tiếng Việt), phân loại tài liệu, điền metadata và phát hiện tài liệu trùng lặp.
- **Ngăn chặn "nghĩa địa tài liệu":** Tự động cảnh báo tài liệu hết hạn hoặc mâu thuẫn giữa các quy định, nhắc chủ sở hữu rà soát định kỳ và chỉ ra các lỗ hổng tri thức cần bổ sung.

---

## 2. Mô hình tổ chức & Phân vai người dùng (Multi-Organization RBAC)

Vì hệ thống vận hành cho **nhiều công ty/tổ chức độc lập (Multi-tenant)**, mô hình phân quyền được chia thành **2 tầng** kết hợp với phạm vi **Phòng ban (Department/Space)** và **Mức bảo mật tài liệu** (`Public nội bộ`, `Nội bộ phòng ban`, `Hạn chế / Mật`):

| Tầng | Vai trò (Role) | Phạm vi & Trách nhiệm chính |
| :--- | :--- | :--- |
| **Cấp Hệ thống** *(Platform)* | **System Admin** | Quản lý danh sách công ty/tổ chức (tenants), cấu hình hạn mức AI, giám sát vận hành hệ thống *(không xem nội dung tài liệu nội bộ của các công ty)* |
| **Cấp Công ty** *(Organization)* | **Company Admin (Org Admin)** | Quản trị toàn bộ không gian của công ty mình: tạo/sửa phòng ban (Spaces), quản lý tài khoản & gán vai trò nhân sự, thiết lập chính sách bảo mật (nhãn mật, chu kỳ rà soát, thời hạn lưu trữ), xem nhật ký kiểm toán (Audit Log) |
| **Cấp Công ty** | **Doc Owner / Department Manager** | Chịu trách nhiệm tính chính xác tài liệu của phòng ban/chuyên mục phụ trách; phân quyền chi tiết trong phòng ban; duyệt/chỉnh sửa/từ chối đề xuất cập nhật của AI (`Change Proposal`); xác nhận rà soát định kỳ (`Verify`); xử lý danh sách lỗ hổng tri thức (`Knowledge Gap`) |
| **Cấp Công ty** | **Editor / Contributor** | Tạo mới, tải lên (PDF/Word/Ảnh scan), chỉnh sửa bản nháp tài liệu trong phạm vi được cấp quyền; gửi đề xuất cập nhật hoặc so sánh phiên bản |
| **Cấp Công ty** | **Viewer / Member** | Đọc tài liệu trong phạm vi được cấp quyền; tìm kiếm & hỏi đáp AI (giới hạn đúng theo quyền); gắn cờ báo tài liệu cũ/thiếu chính xác |

> *Ghi chú mở rộng:* Với doanh nghiệp quy mô lớn ở giai đoạn sau, có thể tách thêm vai trò **Compliance / Security Officer** chuyên trách rà soát dữ liệu nhạy cảm và lịch hủy tài liệu; trong giai đoạn MVP, quyền này do **Company Admin** đảm nhiệm.

---

## 3. Luồng nghiệp vụ cốt lõi

### 3.1. Luồng nạp tài liệu thông minh & kiểm soát bảo mật (IDP)
```mermaid
flowchart LR
    U["Editor tải lên tài liệu (PDF / Word / Ảnh scan)"] --> O["Trích xuất nội dung & OCR tiếng Việt qua Multimodal AI"]
    O --> M["AI phân loại, gợi ý Metadata, Tag, Thư mục"]
    M --> C["Kiểm tra trùng lặp & Quét dữ liệu nhạy cảm (PII)"]
    C --> R["Người tải xác nhận / chỉnh sửa Metadata & Mức bảo mật"]
    R --> I["Lưu 1 Transaction vào PostgreSQL (Tài liệu + Chunk + Vector & Full-Text)"]
```

### 3.2. Luồng hỏi đáp AI có lọc quyền trước truy xuất (Permission-aware Hybrid RAG)
```mermaid
flowchart LR
    Q["Người dùng đặt câu hỏi"] --> P["Lấy phạm vi quyền: Org + Phòng ban + Vai trò + Mức mật"]
    P --> H["SQL trên PostgreSQL: Tìm Keyword (BM25/Full-Text) & Vector (pgvector) CÓ LỌC QUYỀN NGAY TRONG WHERE"]
    H --> F["Gộp kết quả bằng RRF (Java) & Rerank chọn Top đoạn tốt nhất"]
    F --> D{"Đủ nguồn tin cậy?"}
    D -- "Có" --> A["AI trả lời + Trích dẫn đúng trang/đoạn + Nhãn độ tin cậy"]
    D -- "Không" --> G["Thông báo chưa đủ tài liệu xác thực + Tạo Knowledge Gap Ticket"]
```

### 3.3. Luồng quản trị chất lượng tri thức & vòng đời tài liệu
```mermaid
stateDiagram-v2
    [*] --> Draft: Tạo mới / Nạp file
    Draft --> Verified: Doc Owner duyệt & xuất bản
    Verified --> NeedsReview: Quá hạn chu kỳ rà soát
    Verified --> Conflict: AI phát hiện mâu thuẫn với tài liệu/quy định mới
    NeedsReview --> Verified: Doc Owner rà soát & xác nhận lại
    Conflict --> Verified: Doc Owner duyệt AI Change Proposal (Diff)
    Verified --> Archived: Hết hiệu lực / Lưu trữ theo chính sách
    NeedsReview --> Archived: Hết hiệu lực
    Archived --> [*]
```

---

## 4. Phạm vi dự án & Danh sách các phân hệ (Modules)

Dự án gồm **8 phân hệ**, bao phủ trọn vẹn nền tảng Wiki đa tổ chức và **6 trụ cột AI**. Để đảm bảo làm chắc và kiểm soát tốt tiến độ trong **25 ngày làm việc**, mỗi phân hệ phân tách rõ phần **MVP (ưu tiên triển khai trước)** và phần **Mở rộng (Phase sau)**:

| Mã | Phân hệ (Module) | Chức năng tiêu biểu (Bao gồm MVP & Mở rộng) | Phạm vi MVP (25 ngày) |
| :--- | :--- | :--- | :--- |
| **M1** | **Quản trị Tổ chức, Người dùng & Phân quyền** | • Đăng ký/quản lý Công ty (Multi-tenant), Phòng ban/Space<br>• Xác thực (JWT), phân vai 2 tầng (`System Admin`, `Company Admin`, `Doc Owner`, `Editor`, `Viewer`)<br>• Phân quyền truy cập theo Phòng ban, Vai trò và Mức độ bảo mật tài liệu | **Có (Đầy đủ lõi)** |
| **M2** | **Kho Wiki & Quản lý Phiên bản** | • Cấu trúc cây thư mục/Space, trình soạn thảo tài liệu (Markdown/Rich-text)<br>• Gán `Doc Owner`, thẻ (tag), ngày hiệu lực, chu kỳ rà soát<br>• Lưu lịch sử phiên bản (Versioning), khôi phục phiên bản cũ, trạng thái sống (`Draft / Verified / Needs Review / Conflict / Archived`) | **Có (Đầy đủ lõi)** |
| **M3** | **Tự động hóa nạp tài liệu (IDP)** | • Tải lên PDF, Word, ảnh scan; **OCR và trích xuất bố cục/bảng biểu tiếng Việt có dấu**<br>• **Tự phân loại tài liệu** (hợp đồng, quyết định, biên bản, SOP, hóa đơn...)<br>• **Tự điền metadata** (ngày hiệu lực, phòng ban, bên liên quan, giá trị, thời hạn)<br>• **Gợi ý tên file, thẻ (tag), thư mục lưu** và **phát hiện tài liệu trùng lặp / gần giống** | **Có (Cốt lõi):** Parse/OCR tiếng Việt, phân loại, gợi ý metadata/tag/thư mục, cảnh báo trùng lặp.<br>*(Mở rộng: trích xuất bảng biểu scan phức tạp hàng loạt)* |
| **M4** | **Tìm kiếm lai & Hỏi đáp RAG có phân quyền** *(Ưu tiên 1)* | • Hỏi đáp bằng ngôn ngữ tự nhiên, **trích dẫn chính xác tới từng trang, từng đoạn gốc**<br>• **Hybrid Search** (từ khóa BM25/Full-Text + ngữ nghĩa Vector) kết hợp **Rerank**<br>• **Phân quyền ngay ở bước truy xuất (Pre-filtering trong SQL)** — tuyệt đối không lọc sau khi LLM đã đọc<br>• Hiển thị nhãn độ tin cậy nguồn (`Verified` / `Outdated` / `Conflict`) | **Có (Ưu tiên số 1 — Đầy đủ)** |
| **M5** | **Hỗ trợ đọc, soạn thảo & rà soát** | • **Tóm tắt tài liệu dài** theo ý chính<br>• **So sánh 2 phiên bản (Semantic Diff)** và giải thích các thay đổi có ý nghĩa<br>• **Soạn thảo từ mẫu** (SOP, hợp đồng, công văn) dựa trên dữ liệu có sẵn<br>• **Rà soát tuân thủ:** đối chiếu tài liệu/hợp đồng với chính sách nội bộ để đánh dấu rủi ro/thiếu sót<br>• **Dịch và tóm tắt đa ngôn ngữ** | **Có (Cốt lõi):** Tóm tắt tài liệu & So sánh 2 phiên bản.<br>*(Mở rộng: Soạn theo mẫu, rà soát tuân thủ hợp đồng, dịch đa ngôn ngữ)* |
| **M6** | **Quản trị chất lượng tri thức** *(Điểm nhấn khác biệt)* | • **Phát hiện tài liệu lỗi thời, hết hiệu lực hoặc mâu thuẫn nhau** (2 quy định cùng chủ đề nhưng khác nội dung)<br>• Sinh **AI Change Proposal** dạng Diff để Doc Owner duyệt (`Approve / Edit / Reject`)<br>• **Nhắc chủ sở hữu rà soát định kỳ** theo chu kỳ cấu hình<br>• **Phân tích câu hỏi AI không trả lời được (Knowledge Gap)** để gợi ý bổ sung tài liệu mới<br>• Dashboard sức khỏe tri thức (% tài liệu `Verified`, số xung đột, lỗ hổng chờ xử lý) | **Có (Điểm nhấn chính — Đầy đủ lõi)** |
| **M7** | **Bảo mật & Tuân thủ (Security & Compliance)** | • **Tự nhận diện dữ liệu nhạy cảm (PII)** như CCCD, lương, số tài khoản, thông tin khách hàng để cảnh báo & tự gợi ý nhãn bảo mật<br>• **Nhật ký kiểm toán (Audit Log):** ghi vết xem, sửa, tải, hỏi AI<br>• Cảnh báo chia sẻ ra ngoài không phù hợp & phát hiện hành vi truy cập bất thường<br>• Quản lý thời hạn lưu trữ và hủy tài liệu theo chính sách (Retention Policy) | **Có (Nền tảng):** Nhận diện PII khi nạp, gán nhãn bảo mật, Audit Log cơ bản.<br>*(Mở rộng: phát hiện bất thường & lịch hủy tự động)* |
| **M8** | **Agent & Tự động hóa quy trình** *(Làm sau cùng)* | • Gợi ý luồng phê duyệt đa cấp, đẩy tài liệu đến đúng người, nhắc hạn ký, tự lưu trữ sau duyệt<br>• Bắt buộc bước **con người phê duyệt cuối cùng (Human-in-the-loop)** cho hành động quan trọng<br>• Cổng **MCP / API chuẩn** cho trợ lý ngoài (Claude, Copilot...) truy cập kho tri thức theo đúng quyền người dùng | **Chưa làm trong MVP** *(Thuộc Phase sau)* |

---

## 5. Kiến trúc hệ thống & Công nghệ (Tối ưu gọn nhẹ, dễ kiểm soát)

Nguyên tắc thiết kế cho dự án cá nhân 25 ngày: **ít thành phần hạ tầng nhất có thể, một nguồn dữ liệu duy nhất, dễ chạy local và dễ deploy**, nhưng vẫn đáp ứng trọn vẹn tiêu chuẩn kỹ thuật của bài toán doanh nghiệp.

### 5.1. Kiến trúc tổng thể: Modular Monolith + 1 Cơ sở dữ liệu duy nhất
```text
[ReactJS SPA (Vercel)]
        │  REST API (HTTPS + JWT)
        ▼
[Java 21 + Spring Boot 3 — Modular Monolith (1 Backend duy nhất)]
   ├── auth-tenant     (Công ty, Phòng ban, Vai trò, JWT)
   ├── document        (Wiki, Phiên bản, Trạng thái sống)
   ├── idp             (Upload, OCR/Parse, Metadata, PII, Trùng lặp)
   ├── rag             (Hybrid Search SQL + RRF + Rerank + Q&A trích nguồn)
   ├── quality         (Phát hiện mâu thuẫn/cũ, Change Proposal, Knowledge Gap)
   └── audit           (Nhật ký kiểm toán, Dashboard sức khỏe)
        │                                 │
        ▼                                 ▼
[PostgreSQL 16 + pgvector]      [AI API (Gemini API + Rerank)]
  • Dữ liệu nghiệp vụ & quyền     • Embedding, LLM hỏi đáp/so sánh
  • Chunk + Vector + Full-Text    • Multimodal OCR tiếng Việt (PDF/ảnh)
  • Lọc quyền ngay trong SQL      • File gốc lưu Local / Cloudflare R2
```

### 5.2. Chi tiết lựa chọn công nghệ
- **Kiến trúc Backend:** **Modular Monolith** bằng **Java 21 + Spring Boot 3** (Spring Security + JWT, Spring Data JPA, Spring AI / RestClient). Tránh sự rườm rà của Microservice nhưng vẫn phân tách module rõ ràng, dễ mở rộng tách service ở giai đoạn sau.
- **Cơ sở dữ liệu duy nhất — PostgreSQL 16 (`pgvector` + Full-Text `tsvector` / `pg_search`):**
  - Chạy bằng **1 Docker container duy nhất** (`pgvector/pgvector:pg16` hoặc `paradedb/paradedb` khi cần BM25 mở rộng).
  - Lưu chung bảng nghiệp vụ/phân quyền và bảng `document_chunks` trong cùng một transaction ACID.
  - **Giải quyết triệt để bài toán lọc quyền RAG:** Câu truy vấn Keyword và câu truy vấn Vector cùng dùng điều kiện `WHERE org_id = ? AND department_id IN (...) AND security_level <= ?` ngay tại DB, sau đó gộp Top-K bằng công thức **RRF** trong Java Service và gọi bước **Rerank** — không cần đồng bộ 2 DB, dễ hiểu và dễ kiểm chứng.
- **Frontend:** **ReactJS** (Vite + TypeScript + Tailwind CSS + thư viện UI có sẵn như Ant Design / shadcn-ui; tích hợp Markdown editor và Diff Viewer).
- **Tầng AI tinh gọn (giảm số API cần quản lý):**
  - **Gemini API** đảm nhiệm trọn gói **3 tác vụ**: Multimodal OCR & trích xuất metadata tiếng Việt (từ PDF/ảnh scan), tạo Embedding cho tìm kiếm ngữ nghĩa, và LLM cho hỏi đáp trích dẫn / tóm tắt / so sánh phiên bản / phát hiện mâu thuẫn.
  - **Rerank:** Dùng **Cohere Rerank API** (hoặc bước chấm điểm Rerank nhẹ cho Top 10–15 đoạn) trước khi sinh câu trả lời.
- **Lưu trữ file gốc:** Lưu trực tiếp qua giao diện trừu tượng `FileStorageService` (chạy Local Folder khi phát triển, chuyển sang **Cloudflare R2 / S3** bằng 1 biến cấu hình khi deploy).
- **CI/CD với GitHub Actions (2 workflow gọn nhẹ):**
  - `ci.yml`: Tự động chạy `mvn test` (Backend) và `npm run build` (Frontend) mỗi khi push/Pull Request.
  - `deploy.yml`: Tự động đóng gói Docker image Backend deploy lên server (Render / Railway / VPS) và deploy Frontend ReactJS lên **Vercel** khi merge vào nhánh `main`.

---

## 6. Hướng triển khai & Phân chia giai đoạn dự án

**Khung thời gian:** `10/12/2026` → `13/01/2027` (**25 ngày làm việc**, Thứ 2 – Thứ 6; ngày `01/01/2027` là Tết Dương lịch tính làm ngày dự phòng, thực làm 24 ngày).

**Nguyên tắc kiểm soát tiến độ:** Luôn làm xong **luồng chạy xuyên suốt (vertical slice)** ở từng giai đoạn, ưu tiên những phần tạo giá trị và điểm nhấn rõ nhất trước, không sa đà vào tiểu tiết giao diện.

| Giai đoạn | Thời gian (Ngày làm việc) | Số ngày | Nội dung & Sản phẩm đầu ra chính |
| :--- | :--- | :---: | :--- |
| **GĐ 1: Khởi động, Chốt thiết kế DB & Hạ tầng gọn** | `10/12` – `14/12` *(T5, T6, T2)* | 3 ngày | • Chốt tài liệu tổng quan & phạm vi MVP<br>• Thiết kế ERD **PostgreSQL duy nhất** (gồm bảng phân quyền 2 tầng & bảng `document_chunks` chứa vector/full-text)<br>• Khởi tạo repo GitHub (Spring Boot + ReactJS), `docker-compose.yml` (1 container PostgreSQL `pgvector`) & workflow `ci.yml` trên **GitHub Actions** |
| **GĐ 2: Đặc tả nghiệp vụ (SRS) & Bộ dữ liệu mẫu** | `15/12` – `18/12` *(T3 → T6)* | 4 ngày | • Viết tài liệu **SRS rút gọn** (Use Cases, Business Rules, đặc tả API cốt lõi, quy tắc lọc quyền RAG)<br>• Phác thảo Wireframe 5 màn hình chính (Wiki, Upload IDP, Hỏi đáp AI trích dẫn, Change Proposal Diff, Health Dashboard)<br>• Chuẩn bị **15–20 tài liệu mẫu tiếng Việt** (quy định HR, quy trình hoàn ứng, SOP, hợp đồng mẫu có cài sẵn tình huống trùng lặp, mâu thuẫn & dữ liệu nhạy cảm PII) |
| **GĐ 3: Xây dựng Lõi Wiki, Phân quyền & Nạp tài liệu (M1, M2, M3, M7 cơ bản)** | `21/12` – `28/12` *(T2 → T2)* | 6 ngày | • Hoàn thiện Multi-tenant Org/Department, JWT Auth & phân vai 2 tầng<br>• CRUD Wiki, quản lý phiên bản, vòng đời trạng thái & gán Doc Owner<br>• Luồng Upload PDF/Word/Ảnh scan → gọi Multimodal AI trích xuất text/phân loại/gợi ý metadata & tag, cảnh báo trùng lặp, quét PII và ghi Audit Log |
| **GĐ 4: Lõi AI Trọng tâm — Hybrid RAG, So sánh & Chất lượng tri thức (M4, M5, M6)** | `29/12` – `06/01` *(T3 → T4, gồm buffer 01/01)* | 7 ngày *(6 thực làm)* | • Pipeline Chunking + Embedding lưu trực tiếp vào PostgreSQL trong cùng transaction<br>• **M4:** Hybrid Search (SQL Keyword + `pgvector` lọc quyền ngay trong `WHERE`) → RRF → Rerank → Hỏi đáp trích dẫn trang/đoạn & nhãn tin cậy<br>• **M5:** Tóm tắt tài liệu & So sánh 2 phiên bản (Semantic Diff)<br>• **M6:** Phát hiện tài liệu mâu thuẫn/hết hạn → luồng **AI Change Proposal** (Doc Owner duyệt), nhắc rà soát & **Health Dashboard / Knowledge Gap** |
| **GĐ 5: Kiểm thử, Deploy CI/CD & Hoàn thiện** | `07/01` – `13/01` *(T5 → T4)* | 5 ngày | • Kiểm thử nghiệp vụ và **kiểm thử chéo phân quyền RAG** (đảm bảo user phòng ban/công ty khác không thể truy xuất tài liệu ngoài quyền)<br>• Tinh chỉnh prompt, độ chính xác trích dẫn & tốc độ phản hồi<br>• Hoàn thiện `deploy.yml` trên **GitHub Actions** đưa bản chạy thực tế lên mạng, hoàn tất báo cáo & kịch bản trình bày demo |

---

## 7. Hướng phát triển sau MVP (Lộ trình mở rộng)

- **Giai đoạn mở rộng 1 — Hoàn thiện Hỗ trợ soạn thảo & Rà soát tuân thủ (M5 nâng cao):** Bổ sung tính năng sinh tài liệu từ mẫu (SOP, hợp đồng), rà soát điều khoản rủi ro theo chính sách công ty, dịch & tóm tắt đa ngôn ngữ, tối ưu OCR bảng biểu phức tạp (M3).
- **Giai đoạn mở rộng 2 — Bảo mật & Tuân thủ doanh nghiệp (M7 nâng cao):** Tự động phát hiện hành vi truy cập/tải tài liệu bất thường, cảnh báo chia sẻ ra ngoài, cơ chế lưu trữ và tự động hủy tài liệu theo thời hạn pháp lý (Retention Policy), tách riêng vai trò *Compliance Officer*.
- **Giai đoạn mở rộng 3 — Agent & Tích hợp hệ sinh thái (M8):** Xây dựng workflow phê duyệt nhiều cấp, tự động nhắc hạn ký/lưu trữ sau duyệt, và mở **MCP Server / API chuẩn** (có kiểm soát quyền theo người dùng) để kết nối với các trợ lý AI bên ngoài như Claude, Copilot hoặc bot nội bộ trên Lark/Teams/Slack.

---

## 8. Rủi ro chính & Phương án kiểm soát

| Rủi ro | Mức độ | Phương án kiểm soát |
| :--- | :---: | :--- |
| **Rò rỉ thông tin giữa các phòng ban/công ty khi AI trả lời** | Rất cao | Lọc `org_id`, `department_id`, `security_level` bắt buộc ngay trong câu lệnh `WHERE` của PostgreSQL trước bước RRF/Rerank; xây dựng bộ test case kiểm tra chéo phân quyền ở GĐ 5 |
| **Phạm vi 6 trụ cột AI quá rộng so với 25 ngày làm việc** | Cao | Khóa chặt phạm vi MVP ở **Trụ cột 1 (Hybrid RAG lọc quyền)**, **Trụ cột 2 (IDP lõi)**, **Trụ cột 4 (Quản trị chất lượng tri thức)** và phần lõi của Trụ cột 3 & 5; đẩy **Trụ cột 6 (Agent/MCP)** sang giai đoạn mở rộng |
| **Giới hạn tốc độ (rate-limit) hoặc chi phí API AI khi xử lý nhiều tài liệu** | Trung bình | Giới hạn kích thước/số trang file trong MVP, chỉ re-embed những đoạn (chunk) có nội dung thay đổi, và lưu cache kết quả tóm tắt/phân tích trong PostgreSQL |
| **Chất lượng OCR tiếng Việt & độ chính xác metadata trích xuất tự động** | Trung bình | Áp dụng cơ chế AI điền sẵn + người tải xác nhận/sửa nhanh trước khi lưu; sử dụng Multimodal LLM hỗ trợ tiếng Việt tốt cho file ảnh/PDF scan |
