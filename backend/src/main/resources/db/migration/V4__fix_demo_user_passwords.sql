-- =============================================================================
-- V4__fix_demo_user_passwords.sql
-- Fix BCrypt(10) password hashes for seeded demo accounts to match 'PulseWiki@2026'
-- (V3 contained a placeholder hash; per Flyway immutability rules, repair via V4)
-- =============================================================================

UPDATE users
SET password_hash = crypt('PulseWiki@2026', gen_salt('bf', 10))
WHERE email IN (
    'admin@alpha.vn',
    'owner.hr@alpha.vn',
    'editor@alpha.vn',
    'viewer@alpha.vn',
    'admin@beta.vn'
)
  AND password_hash = '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy';
