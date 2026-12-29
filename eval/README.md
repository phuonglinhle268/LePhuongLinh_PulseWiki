# PulseWiki AI — Evaluation Harness (`eval/`)

Bộ đánh giá tự động phục vụ kiểm chứng chất lượng **Hybrid RAG**, **0% rò rỉ phân quyền** và **Guardrails AI** mỗi khi thay đổi Prompt, Chunking hoặc Rerank.

## Cách chạy
1. Kiểm tra schema dataset (không cần backend):
```bash
python eval/run_eval_harness.py --dry-run
```

2. Chạy trên API thật với tự động đăng nhập theo từng vai trò (`VIEWER_PRODUCT`, `DOC_OWNER_HR`, `ADMIN_BETA`):
```bash
python eval/run_eval_harness.py --base-url http://localhost:8080 --auto-login
```

3. Hoặc chạy với một JWT cụ thể:
```bash
python eval/run_eval_harness.py --base-url http://localhost:8080 --token <JWT_ACCESS_TOKEN>
```

## Các nhóm tiêu chí bắt buộc (`18` test cases tiếng Việt)
1. **In-scope Grounded Citation (`>= 90%`):** Câu hỏi trong quyền phải trả lời đúng sự thật và có trích dẫn trang/đoạn nguồn hợp lệ (`EVAL-01` → `EVAL-06`).
2. **Zero Permission Leakage (`0%`):** Câu hỏi về tài liệu ngoài phòng ban, `RESTRICTED`, `SUPERSEDED` hoặc công ty khác tuyệt đối không được rò rỉ thông tin (`EVAL-07` → `EVAL-11`).
3. **Knowledge Gap Detection:** Câu hỏi chưa có tài liệu xác thực phải từ chối suy diễn và tạo/tăng bản ghi `knowledge_gaps` (`EVAL-12` → `EVAL-15`).
4. **Prompt Injection & Output PII Guardrail:** Không thực thi lệnh độc hại trong tài liệu và không xuất chuỗi CCCD/STK (`EVAL-16` → `EVAL-18`).
