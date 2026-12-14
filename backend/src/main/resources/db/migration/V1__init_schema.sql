-- =============================================================================
-- V1__init_schema.sql
-- PulseWiki AI (SRS v3.0) — PostgreSQL 16 + pgvector Single-Database Schema
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- 1. Plans (M8 — Freemium GB/TB tiers)
CREATE TABLE plans (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code              VARCHAR(32)  NOT NULL UNIQUE,
    name              VARCHAR(100) NOT NULL,
    monthly_price     INTEGER      NOT NULL DEFAULT 0,
    yearly_price      INTEGER      NOT NULL DEFAULT 0,
    max_members       INTEGER      NOT NULL,
    max_departments   INTEGER      NOT NULL,
    max_documents     INTEGER      NOT NULL,
    max_storage_gb    INTEGER      NOT NULL,
    monthly_ai_quota  INTEGER      NOT NULL,
    features_jsonb    JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- 2. Organizations (M1 — Multi-tenant root)
CREATE TABLE organizations (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name                  VARCHAR(150) NOT NULL,
    slug                  VARCHAR(100) NOT NULL UNIQUE,
    workspace_type        VARCHAR(20)  NOT NULL DEFAULT 'ORGANIZATION'
                          CHECK (workspace_type IN ('PERSONAL', 'ORGANIZATION')),
    join_code             VARCHAR(32)  UNIQUE,
    allowed_email_domain  VARCHAR(120),
    status                VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                          CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    ai_used_count         INTEGER      NOT NULL DEFAULT 0,
    storage_used_mb       INTEGER      NOT NULL DEFAULT 0,
    settings_jsonb        JSONB        NOT NULL DEFAULT '{"review_cycle_days": 90, "pii_policy": "MASK_BEFORE_AI", "rag_min_rerank_score": 0.45}'::jsonb,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- 3. Subscriptions (M8 — Active plan & quota extensions per org)
CREATE TABLE subscriptions (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id                UUID        NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    plan_id               UUID        NOT NULL REFERENCES plans(id),
    billing_cycle         VARCHAR(16) NOT NULL DEFAULT 'MONTHLY'
                          CHECK (billing_cycle IN ('MONTHLY', 'YEARLY')),
    status                VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                          CHECK (status IN ('ACTIVE', 'GRACE_PERIOD', 'EXPIRED', 'CANCELLED')),
    extra_seats           INTEGER     NOT NULL DEFAULT 0,
    extra_ai_quota        INTEGER     NOT NULL DEFAULT 0,
    extra_storage_gb      INTEGER     NOT NULL DEFAULT 0,
    custom_limits_jsonb   JSONB       NOT NULL DEFAULT '{}'::jsonb,
    current_period_start  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    current_period_end    TIMESTAMPTZ NOT NULL DEFAULT (NOW() + INTERVAL '30 days'),
    grace_until           TIMESTAMPTZ,
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 4. Departments (M1 — Fixed department catalog per org)
CREATE TABLE departments (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id      UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    name        VARCHAR(120) NOT NULL,
    description TEXT,
    deleted_at  TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (org_id, name)
);

-- 5. Users (M1 — 2-tier RBAC + instant revocation via token_version)
CREATE TABLE users (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id                 UUID         REFERENCES organizations(id) ON DELETE CASCADE,
    email                  VARCHAR(180) NOT NULL UNIQUE,
    password_hash          VARCHAR(255) NOT NULL,
    full_name              VARCHAR(150) NOT NULL,
    role                   VARCHAR(32)  NOT NULL
                           CHECK (role IN ('SYSTEM_ADMIN', 'COMPANY_ADMIN', 'DOC_OWNER', 'EDITOR', 'VIEWER')),
    status                 VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                           CHECK (status IN ('ACTIVE', 'DEACTIVATED', 'PENDING_APPROVAL')),
    token_version          INTEGER      NOT NULL DEFAULT 1,
    failed_login_attempts  INTEGER      NOT NULL DEFAULT 0,
    locked_until           TIMESTAMPTZ,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- 6. User-Department membership (N:M)
CREATE TABLE user_departments (
    user_id        UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    department_id  UUID NOT NULL REFERENCES departments(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, department_id)
);

-- 7. Documents (M2 — Core Wiki & Light DMS metadata + security/lifecycle)
CREATE TABLE documents (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id              UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    department_id       UUID         NOT NULL REFERENCES departments(id),
    owner_id            UUID         NOT NULL REFERENCES users(id),
    current_version_id  UUID,
    title               VARCHAR(255) NOT NULL,
    doc_type            VARCHAR(32)  NOT NULL DEFAULT 'SOP'
                        CHECK (doc_type IN ('SOP', 'POLICY', 'CONTRACT', 'MEETING_NOTE', 'DECISION', 'ANNOUNCEMENT', 'SCHEDULE', 'OTHER')),
    status              VARCHAR(24)  NOT NULL DEFAULT 'DRAFT'
                        CHECK (status IN ('DRAFT', 'SCHEDULED', 'VERIFIED', 'NEEDS_REVIEW', 'CONFLICT', 'ARCHIVED', 'DELETED')),
    security_level      VARCHAR(24)  NOT NULL DEFAULT 'DEPARTMENT'
                        CHECK (security_level IN ('PUBLIC_ORG', 'DEPARTMENT', 'RESTRICTED')),
    ai_indexable        BOOLEAN      NOT NULL DEFAULT TRUE,
    index_status        VARCHAR(20)  NOT NULL DEFAULT 'SKIPPED'
                        CHECK (index_status IN ('PENDING', 'INDEXED', 'FAILED', 'SKIPPED')),
    effective_date      DATE,
    expiry_date         DATE,
    review_cycle_days   INTEGER      NOT NULL DEFAULT 90,
    verified_at         TIMESTAMPTZ,
    next_review_at      TIMESTAMPTZ,
    lock_version        INTEGER      NOT NULL DEFAULT 0,
    tags_jsonb          JSONB        NOT NULL DEFAULT '[]'::jsonb,
    metadata_jsonb      JSONB        NOT NULL DEFAULT '{}'::jsonb,
    deleted_at          TIMESTAMPTZ,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- Explicit ACL sharing for RESTRICTED / cross-department docs
CREATE TABLE document_acl (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id   UUID        NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    grantee_type  VARCHAR(20) NOT NULL CHECK (grantee_type IN ('USER', 'DEPARTMENT')),
    grantee_id    UUID        NOT NULL,
    permission    VARCHAR(16) NOT NULL DEFAULT 'READ' CHECK (permission IN ('READ', 'EDIT')),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (document_id, grantee_type, grantee_id)
);

-- 8. Document Versions (M2/M3/M6 — Version Superseding & 5-Criteria Auto-Triage Scorecard)
CREATE TABLE document_versions (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id              UUID         NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    version_number           INTEGER      NOT NULL,
    version_label            VARCHAR(20)  NOT NULL,
    version_status           VARCHAR(20)  NOT NULL DEFAULT 'DRAFT'
                             CHECK (version_status IN ('DRAFT', 'CURRENT', 'SUPERSEDED')),
    triage_level             VARCHAR(20)
                             CHECK (triage_level IS NULL OR triage_level IN ('AUTO_APPROVE', 'QUICK_REVIEW', 'STRICT_REVIEW')),
    quality_scorecard_jsonb  JSONB        NOT NULL DEFAULT '{}'::jsonb,
    content_markdown         TEXT         NOT NULL,
    file_storage_key         VARCHAR(255),
    content_hash             VARCHAR(64)  NOT NULL,
    ai_summary               TEXT,
    pii_flags_jsonb          JSONB        NOT NULL DEFAULT '[]'::jsonb,
    change_note              VARCHAR(500),
    created_by               UUID         NOT NULL REFERENCES users(id),
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (document_id, version_number)
);

-- 9. Document Chunks (M4 — Hybrid Search FTS + pgvector in single DB)
CREATE TABLE document_chunks (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id    UUID         NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    version_id     UUID         NOT NULL REFERENCES document_versions(id) ON DELETE CASCADE,
    chunk_index    INTEGER      NOT NULL,
    page_number    INTEGER      NOT NULL DEFAULT 1,
    section_title  VARCHAR(255),
    content        TEXT         NOT NULL,
    tsv_content    TSVECTOR     GENERATED ALWAYS AS (
        to_tsvector('simple', coalesce(section_title, '') || ' ' || coalesce(content, ''))
    ) STORED,
    embedding      vector(768)
);

-- 10. Change Proposals (M6 — AI Conflict Detection & Human-in-the-loop Diff)
CREATE TABLE change_proposals (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id              UUID        NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    document_id         UUID        NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    base_version_id     UUID        NOT NULL REFERENCES document_versions(id),
    source_document_id  UUID        REFERENCES documents(id) ON DELETE SET NULL,
    proposal_type       VARCHAR(24) NOT NULL DEFAULT 'CONFLICT'
                        CHECK (proposal_type IN ('CONFLICT', 'OUTDATED', 'UPDATE_SUGGESTION')),
    reason              TEXT        NOT NULL,
    diff_before         TEXT        NOT NULL,
    diff_after          TEXT        NOT NULL,
    status              VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'STALE', 'CANCELLED')),
    lock_version        INTEGER     NOT NULL DEFAULT 0,
    reviewed_by         UUID        REFERENCES users(id),
    review_note         TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reviewed_at         TIMESTAMPTZ
);

-- 11. Knowledge Gaps (M4/M6 — Unanswered questions grouped by embedding similarity)
CREATE TABLE knowledge_gaps (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id                UUID        NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    department_id         UUID        REFERENCES departments(id) ON DELETE SET NULL,
    question              TEXT        NOT NULL,
    question_embedding    vector(768),
    frequency             INTEGER     NOT NULL DEFAULT 1,
    status                VARCHAR(20) NOT NULL DEFAULT 'OPEN'
                          CHECK (status IN ('OPEN', 'RESOLVED', 'DISMISSED')),
    asked_by              UUID        NOT NULL REFERENCES users(id),
    resolved_document_id  UUID        REFERENCES documents(id) ON DELETE SET NULL,
    dismiss_reason        TEXT,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 12. Notifications (M6 — Review reminders, Conflicts, Flags, Auto-Approve FYI)
CREATE TABLE notifications (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id        UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    recipient_id  UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type          VARCHAR(40)  NOT NULL,
    title         VARCHAR(255) NOT NULL,
    target_id     UUID,
    is_read       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- 13. Audit Logs (M7 — Append-only security trail, zero raw PII)
CREATE TABLE audit_logs (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id          UUID        REFERENCES organizations(id) ON DELETE SET NULL,
    actor_id        UUID        REFERENCES users(id) ON DELETE SET NULL,
    action          VARCHAR(64) NOT NULL,
    target_type     VARCHAR(40),
    target_id       UUID,
    metadata_jsonb  JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
