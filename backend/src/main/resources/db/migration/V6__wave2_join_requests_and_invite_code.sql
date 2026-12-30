-- =============================================================================
-- V6__wave2_join_requests_and_invite_code.sql
-- Bảng join_requests cho luồng nhân viên xin gia nhập công ty bằng mã mời (KAN-167 / UC-00)
-- =============================================================================

CREATE TABLE IF NOT EXISTS join_requests (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id        UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    email         VARCHAR(180) NOT NULL,
    full_name     VARCHAR(150) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    note          TEXT,
    status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING'
                  CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    reviewed_by   UUID         REFERENCES users(id) ON DELETE SET NULL,
    reviewed_at   TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_join_requests_org_status
    ON join_requests (org_id, status, created_at DESC);
