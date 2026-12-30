-- =============================================================================
-- V5__add_user_avatar_url.sql
-- Thêm cột avatar_url cho bảng users để hỗ trợ ảnh đại diện cá nhân (KAN-161/162)
-- =============================================================================

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS avatar_url TEXT;
