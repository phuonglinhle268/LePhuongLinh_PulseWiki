-- =============================================================================
-- V7__wave2_join_request_reject_reason.sql
-- Thêm cột reject_reason cho bảng join_requests để lưu lý do từ chối (KAN-167/170)
-- =============================================================================

ALTER TABLE join_requests
    ADD COLUMN IF NOT EXISTS reject_reason TEXT;
