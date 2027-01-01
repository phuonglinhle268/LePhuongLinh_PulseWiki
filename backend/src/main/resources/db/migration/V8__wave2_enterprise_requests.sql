-- =============================================================================
-- V8__wave2_enterprise_requests.sql
-- KAN-171: Bang yeu cau goi ENTERPRISE, seed goi ENTERPRISE & SYSTEM_ADMIN demo
-- =============================================================================

-- 1. Seed goi ENTERPRISE (han muc mac dinh khi chua tuy chinh)
INSERT INTO plans (id, code, name, monthly_price, yearly_price, max_members, max_departments, max_documents, max_storage_gb, monthly_ai_quota, features_jsonb)
VALUES (
    '11111111-1111-1111-1111-111111111104',
    'ENTERPRISE',
    'Gói Enterprise (Tùy chỉnh)',
    0,
    0,
    500,
    999,
    50000,
    5120,
    20000,
    '{"ocr": true, "auto_triage": true, "change_proposal": true, "audit_export": true, "custom_pii_policy": true, "custom_limits": true}'::jsonb
)
ON CONFLICT (code) DO NOTHING;

-- 2. Seed tai khoan SYSTEM_ADMIN demo (mat khau dev: PulseWiki@2026)
INSERT INTO users (id, org_id, email, password_hash, full_name, role, status, token_version)
VALUES (
    '55555555-5555-5555-5555-555555555500',
    NULL,
    'sysadmin@pulsewiki.vn',
    crypt('PulseWiki@2026', gen_salt('bf', 10)),
    'Quản trị Nền tảng',
    'SYSTEM_ADMIN',
    'ACTIVE',
    1
)
ON CONFLICT (email) DO NOTHING;

-- 3. Bang yeu cau nang cap goi ENTERPRISE (UC-02 / KAN-171)
CREATE TABLE IF NOT EXISTS enterprise_requests (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id                UUID        NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    requested_by          UUID        NOT NULL REFERENCES users(id),
    contact_email         VARCHAR(180),
    note                  TEXT,
    custom_limits_jsonb   JSONB       NOT NULL DEFAULT '{}'::jsonb,
    status                VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                          CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    review_note           TEXT,
    reviewed_by           UUID        REFERENCES users(id),
    reviewed_at           TIMESTAMPTZ,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_enterprise_requests_org_status
    ON enterprise_requests (org_id, status, created_at DESC);
