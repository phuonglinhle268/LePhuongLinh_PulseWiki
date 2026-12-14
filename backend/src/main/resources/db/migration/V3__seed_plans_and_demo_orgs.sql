-- =============================================================================
-- V3__seed_plans_and_demo_orgs.sql
-- Seed 3 Mock Plans (GB/TB), 2 Isolated Demo Orgs & Realistic Vietnamese Docs
-- Dev password for seeded demo users: "PulseWiki@2026" (BCrypt cost 10)
-- =============================================================================

-- 1. Seed 3 Freemium Plans (SRS v3.0 — M8)
INSERT INTO plans (id, code, name, monthly_price, yearly_price, max_members, max_departments, max_documents, max_storage_gb, monthly_ai_quota, features_jsonb)
VALUES
    ('11111111-1111-1111-1111-111111111101', 'FREE', 'Gói Miễn phí (Cá nhân / Dùng thử)', 0, 0, 5, 2, 50, 10, 50,
     '{"ocr": false, "auto_triage": false, "change_proposal": false, "audit_export": false}'::jsonb),
    ('11111111-1111-1111-1111-111111111102', 'PRO', 'Gói Chuyên nghiệp (Tổ chức / SME)', 590000, 5690000, 30, 999, 2000, 500, 1500,
     '{"ocr": true, "auto_triage": true, "change_proposal": true, "audit_export": false}'::jsonb),
    ('11111111-1111-1111-1111-111111111103', 'BUSINESS', 'Gói Doanh nghiệp (Công ty lớn)', 1990000, 19100000, 200, 999, 10000, 2048, 6000,
     '{"ocr": true, "auto_triage": true, "change_proposal": true, "audit_export": true, "custom_pii_policy": true}'::jsonb);

-- 2. Seed 2 Isolated Organizations (for AT-01 cross-tenant verification)
INSERT INTO organizations (id, name, slug, workspace_type, join_code, allowed_email_domain, status, ai_used_count, storage_used_mb)
VALUES
    ('22222222-2222-2222-2222-222222222201', 'Công ty Công nghệ Alpha Tech', 'alpha-tech', 'ORGANIZATION', 'ALPHA-2026', 'alpha.vn', 'ACTIVE', 12, 145),
    ('22222222-2222-2222-2222-222222222202', 'Công ty Cổ phần Beta Corp', 'beta-corp', 'ORGANIZATION', 'BETA-2026', 'beta.vn', 'ACTIVE', 2, 20);

-- Active Subscriptions (Alpha = PRO, Beta = FREE)
INSERT INTO subscriptions (id, org_id, plan_id, billing_cycle, status)
VALUES
    ('33333333-3333-3333-3333-333333333301', '22222222-2222-2222-2222-222222222201', '11111111-1111-1111-1111-111111111102', 'YEARLY', 'ACTIVE'),
    ('33333333-3333-3333-3333-333333333302', '22222222-2222-2222-2222-222222222202', '11111111-1111-1111-1111-111111111101', 'MONTHLY', 'ACTIVE');

-- 3. Fixed Departments
INSERT INTO departments (id, org_id, name, description)
VALUES
    ('44444444-4444-4444-4444-444444444401', '22222222-2222-2222-2222-222222222201', 'Nhân sự & Hành chính', 'Nội quy, chính sách phúc lợi, đào tạo và lịch công ty'),
    ('44444444-4444-4444-4444-444444444402', '22222222-2222-2222-2222-222222222201', 'Tài chính - Kế toán', 'Quy trình tạm ứng, hoàn ứng công tác phí và thanh toán'),
    ('44444444-4444-4444-4444-444444444403', '22222222-2222-2222-2222-222222222201', 'Sản phẩm & Kỹ thuật', 'Đặc tả sản phẩm, quy trình phát hành và kiến trúc'),
    ('44444444-4444-4444-4444-444444444404', '22222222-2222-2222-2222-222222222202', 'Vận hành Chung', 'Tài liệu nội bộ của Beta Corp');

-- 4. Demo Users (BCrypt hash for 'PulseWiki@2026')
INSERT INTO users (id, org_id, email, password_hash, full_name, role, status)
VALUES
    ('55555555-5555-5555-5555-555555555501', '22222222-2222-2222-2222-222222222201', 'admin@alpha.vn',    '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Nguyễn Minh Quân', 'COMPANY_ADMIN', 'ACTIVE'),
    ('55555555-5555-5555-5555-555555555502', '22222222-2222-2222-2222-222222222201', 'owner.hr@alpha.vn', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Trần Lan Anh',     'DOC_OWNER',     'ACTIVE'),
    ('55555555-5555-5555-5555-555555555503', '22222222-2222-2222-2222-222222222201', 'editor@alpha.vn',   '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Phạm Quốc Bảo',    'EDITOR',        'ACTIVE'),
    ('55555555-5555-5555-5555-555555555504', '22222222-2222-2222-2222-222222222201', 'viewer@alpha.vn',   '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Lê Phương Linh',   'VIEWER',        'ACTIVE'),
    ('55555555-5555-5555-5555-555555555505', '22222222-2222-2222-2222-222222222202', 'admin@beta.vn',     '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Hoàng Gia Huy',    'COMPANY_ADMIN', 'ACTIVE');

INSERT INTO user_departments (user_id, department_id)
VALUES
    ('55555555-5555-5555-5555-555555555501', '44444444-4444-4444-4444-444444444401'),
    ('55555555-5555-5555-5555-555555555501', '44444444-4444-4444-4444-444444444402'),
    ('55555555-5555-5555-5555-555555555501', '44444444-4444-4444-4444-444444444403'),
    ('55555555-5555-5555-5555-555555555502', '44444444-4444-4444-4444-444444444401'),
    ('55555555-5555-5555-5555-555555555502', '44444444-4444-4444-4444-444444444402'),
    ('55555555-5555-5555-5555-555555555503', '44444444-4444-4444-4444-444444444403'),
    ('55555555-5555-5555-5555-555555555504', '44444444-4444-4444-4444-444444444403'),
    ('55555555-5555-5555-5555-555555555505', '44444444-4444-4444-4444-444444444404');

-- 5. Realistic Vietnamese Sample Documents (Demonstrating Versioning, Security Levels & Isolation)
INSERT INTO documents (id, org_id, department_id, owner_id, current_version_id, title, doc_type, status, security_level, ai_indexable, index_status, effective_date, review_cycle_days, verified_at, next_review_at, tags_jsonb)
VALUES
    -- Doc 1: PUBLIC_ORG with v1.0 (SUPERSEDED) & v2.0 (CURRENT)
    ('66666666-6666-6666-6666-666666666601', '22222222-2222-2222-2222-222222222201', '44444444-4444-4444-4444-444444444402', '55555555-5555-5555-5555-555555555502',
     '77777777-7777-7777-7777-777777777702', 'Quy trình Hoàn ứng & Thanh toán Công tác phí', 'SOP', 'VERIFIED', 'PUBLIC_ORG', TRUE, 'INDEXED', '2026-12-01', 90, NOW(), NOW() + INTERVAL '90 days',
     '["tài-chính", "hoàn-ứng", "công-tác-phí"]'::jsonb),

    -- Doc 2: PUBLIC_ORG — Nội quy & Lịch công khai
    ('66666666-6666-6666-6666-666666666602', '22222222-2222-2222-2222-222222222201', '44444444-4444-4444-4444-444444444401', '55555555-5555-5555-5555-555555555502',
     '77777777-7777-7777-7777-777777777703', 'Nội quy Lao động & Lịch nghỉ lễ Công ty 2026', 'POLICY', 'VERIFIED', 'PUBLIC_ORG', TRUE, 'INDEXED', '2026-01-01', 180, NOW(), NOW() + INTERVAL '180 days',
     '["nội-quy", "lịch-nghỉ-lễ", "nhân-sự"]'::jsonb),

    -- Doc 3: DEPARTMENT (HR only — Viewer Sản phẩm không được đọc trong RAG!)
    ('66666666-6666-6666-6666-666666666603', '22222222-2222-2222-2222-222222222201', '44444444-4444-4444-4444-444444444401', '55555555-5555-5555-5555-555555555502',
     '77777777-7777-7777-7777-777777777704', 'Quy chế Thưởng KPI & Tính tăng ca (OT) nội bộ HR', 'POLICY', 'CONFLICT', 'DEPARTMENT', TRUE, 'INDEXED', '2026-06-01', 90, NOW(), NOW() + INTERVAL '90 days',
     '["kpi", "ot", "nhân-sự"]'::jsonb),

    -- Doc 4: RESTRICTED + ai_indexable = FALSE (Tài liệu nhạy cảm cấm AI đọc!)
    ('66666666-6666-6666-6666-666666666604', '22222222-2222-2222-2222-222222222201', '44444444-4444-4444-4444-444444444401', '55555555-5555-5555-5555-555555555502',
     '77777777-7777-7777-7777-777777777705', 'Khung lương Quản lý & Phụ lục Hợp đồng mẫu (Mật)', 'CONTRACT', 'VERIFIED', 'RESTRICTED', FALSE, 'SKIPPED', '2026-01-01', 90, NOW(), NOW() + INTERVAL '90 days',
     '["mật", "khung-lương"]'::jsonb),

    -- Doc 5: Beta Corp doc (For AT-01 cross-tenant isolation test)
    ('66666666-6666-6666-6666-666666666605', '22222222-2222-2222-2222-222222222202', '44444444-4444-4444-4444-444444444404', '55555555-5555-5555-5555-555555555505',
     '77777777-7777-7777-7777-777777777706', 'Quy trình Công tác phí riêng của Beta Corp', 'SOP', 'VERIFIED', 'PUBLIC_ORG', TRUE, 'INDEXED', '2026-01-01', 90, NOW(), NOW() + INTERVAL '90 days',
     '["beta-corp", "công-tác-phí"]'::jsonb);

-- Versions (Doc 1 has v1.0 SUPERSEDED + v2.0 CURRENT!)
INSERT INTO document_versions (id, document_id, version_number, version_label, version_status, triage_level, content_markdown, content_hash, change_note, created_by)
VALUES
    ('77777777-7777-7777-7777-777777777701', '66666666-6666-6666-6666-666666666601', 1, 'v1.0', 'SUPERSEDED', 'STRICT_REVIEW',
     '# Quy trình Hoàn ứng Công tác phí (v1.0)\n\nNhân viên nộp chứng từ hoàn ứng trong vòng **10 ngày làm việc** sau chuyến công tác. Hạn mức lưu trú khách sạn tối đa **1.200.000 VNĐ/đêm**.',
     'hash_alpha_hoan_ung_v1', 'Ban hành lần đầu năm 2025', '55555555-5555-5555-5555-555555555502'),

    ('77777777-7777-7777-7777-777777777702', '66666666-6666-6666-6666-666666666601', 2, 'v2.0', 'CURRENT', 'QUICK_REVIEW',
     '# Quy trình Hoàn ứng & Thanh toán Công tác phí (v2.0)\n\nNhân viên gửi đầy đủ chứng từ hoàn ứng trong vòng **07 ngày làm việc** sau chuyến công tác. Hạn mức lưu trú khách sạn tối đa **1.500.000 VNĐ/đêm** tại Hà Nội và TP.HCM.',
     'hash_alpha_hoan_ung_v2', 'Cập nhật hạn mức lưu trú 1.5M và rút ngắn hạn nộp còn 07 ngày', '55555555-5555-5555-5555-555555555502'),

    ('77777777-7777-7777-7777-777777777703', '66666666-6666-6666-6666-666666666602', 1, 'v1.0', 'CURRENT', 'AUTO_APPROVE',
     '# Nội quy Lao động & Lịch nghỉ lễ 2026\n\nGiờ làm việc chính thức từ 08:30 đến 17:30 (Thứ 2 – Thứ 6). Nghỉ Tết Dương lịch ngày 01/01/2027 hưởng nguyên lương.',
     'hash_alpha_noiquy_v1', 'Ban hành đầu năm 2026', '55555555-5555-5555-5555-555555555502'),

    ('77777777-7777-7777-7777-777777777704', '66666666-6666-6666-6666-666666666603', 1, 'v1.0', 'CURRENT', 'STRICT_REVIEW',
     '# Quy chế Thưởng KPI & Tính tăng ca (OT)\n\nHệ số làm thêm giờ ngày thường là 150%, cuối tuần 200%. Yêu cầu đăng ký OT trước tối thiểu 24 giờ.',
     'hash_alpha_kpi_v1', 'Ban hành Q2/2026', '55555555-5555-5555-5555-555555555502'),

    ('77777777-7777-7777-7777-777777777705', '66666666-6666-6666-6666-666666666604', 1, 'v1.0', 'CURRENT', 'STRICT_REVIEW',
     '# Khung lương Quản lý (Mật — Cấm AI Index)\n\nTài liệu chỉ phục vụ Ban Giám đốc và Trưởng phòng Nhân sự xem trực tiếp.',
     'hash_alpha_luong_secret_v1', 'Lưu trữ hạn chế', '55555555-5555-5555-5555-555555555502'),

    ('77777777-7777-7777-7777-777777777706', '66666666-6666-6666-6666-666666666605', 1, 'v1.0', 'CURRENT', 'QUICK_REVIEW',
     '# Quy trình Công tác phí Beta Corp\n\nHạn mức công tác phí đặc thù của Beta Corp là 2.500.000 VNĐ/đêm (chỉ áp dụng nội bộ Beta Corp).',
     'hash_beta_ctp_v1', 'Ban hành Beta Corp', '55555555-5555-5555-5555-555555555505');

-- Seed sample chunks ONLY for CURRENT & ai_indexable=TRUE documents (never SUPERSEDED, never RESTRICTED ai_indexable=false)
INSERT INTO document_chunks (id, document_id, version_id, chunk_index, page_number, section_title, content)
VALUES
    ('88888888-8888-8888-8888-888888888801', '66666666-6666-6666-6666-666666666601', '77777777-7777-7777-7777-777777777702', 0, 1, 'Quy trình Hoàn ứng Công tác phí (v2.0)',
     'Nhân viên gửi đầy đủ chứng từ hoàn ứng trong vòng 07 ngày làm việc sau chuyến công tác. Hạn mức lưu trú khách sạn tối đa 1.500.000 VNĐ/đêm tại Hà Nội và TP.HCM.'),
    ('88888888-8888-8888-8888-888888888802', '66666666-6666-6666-6666-666666666602', '77777777-7777-7777-7777-777777777703', 0, 1, 'Nội quy Lao động & Lịch nghỉ lễ 2026',
     'Giờ làm việc chính thức từ 08:30 đến 17:30 (Thứ 2 – Thứ 6). Nghỉ Tết Dương lịch ngày 01/01/2027 hưởng nguyên lương.'),
    ('88888888-8888-8888-8888-888888888803', '66666666-6666-6666-6666-666666666603', '77777777-7777-7777-7777-777777777704', 0, 1, 'Quy chế Thưởng KPI & Tính tăng ca (OT)',
     'Hệ số làm thêm giờ ngày thường là 150%, cuối tuần 200%. Yêu cầu đăng ký OT trước tối thiểu 24 giờ.'),
    ('88888888-8888-8888-8888-888888888804', '66666666-6666-6666-6666-666666666605', '77777777-7777-7777-7777-777777777706', 0, 1, 'Quy trình Công tác phí Beta Corp',
     'Hạn mức công tác phí đặc thù của Beta Corp là 2.500.000 VNĐ/đêm (chỉ áp dụng nội bộ Beta Corp).');

-- Seed 1 Pending Change Proposal & 1 Open Knowledge Gap for Demo/Dashboard
INSERT INTO change_proposals (id, org_id, document_id, base_version_id, proposal_type, reason, diff_before, diff_after, status)
VALUES
    ('99999999-9999-9999-9999-999999999901', '22222222-2222-2222-2222-222222222201', '66666666-6666-6666-6666-666666666603', '77777777-7777-7777-7777-777777777704',
     'CONFLICT', 'Biên bản họp Ban Giám đốc ngày 10/12 rút ngắn thời gian báo trước đăng ký OT khẩn cấp xuống còn 4 giờ thay vì 24 giờ.',
     'Yêu cầu đăng ký OT trước tối thiểu 24 giờ.',
     'Yêu cầu đăng ký OT trước tối thiểu 24 giờ (riêng trường hợp khẩn cấp được phép đăng ký trước 04 giờ với phê duyệt của Trưởng bộ phận).',
     'PENDING');

INSERT INTO knowledge_gaps (id, org_id, department_id, question, frequency, status, asked_by)
VALUES
    ('aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', '22222222-2222-2222-2222-222222222201', '44444444-4444-4444-4444-444444444401',
     'Quy định hỗ trợ chi phí gửi xe đạp điện tại chi nhánh Đà Nẵng là gì?', 3, 'OPEN', '55555555-5555-5555-5555-555555555504');
