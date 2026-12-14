-- =============================================================================
-- V2__indexes_and_fts.sql
-- Hybrid Search (HNSW Vector + GIN Full-Text) & Pre-filtering Security Indexes
-- =============================================================================

-- Semantic Vector Index (pgvector HNSW cosine distance)
CREATE INDEX idx_chunks_embedding_hnsw
    ON document_chunks USING hnsw (embedding vector_cosine_ops);

-- Keyword Full-Text Search Index (PostgreSQL GIN on 'simple' Vietnamese-safe tsvector)
CREATE INDEX idx_chunks_tsv_gin
    ON document_chunks USING gin (tsv_content);

-- Lookup chunks by document/version during re-indexing & soft-delete cleanup
CREATE INDEX idx_chunks_doc_version
    ON document_chunks (document_id, version_id);

-- Composite Pre-filtering Index for Permission-aware Hybrid RAG (BR-M4-01)
CREATE INDEX idx_docs_rag_filter
    ON documents (org_id, status, ai_indexable, index_status, security_level, department_id)
    WHERE deleted_at IS NULL;

-- Fast duplicate hash detection & version status lookups (UC-07, UC-10)
CREATE INDEX idx_versions_hash
    ON document_versions (content_hash);

CREATE INDEX idx_versions_doc_status
    ON document_versions (document_id, version_status);

-- Fast ACL lookup for RESTRICTED / cross-department sharing
CREATE INDEX idx_acl_lookup
    ON document_acl (grantee_type, grantee_id);

-- Semantic deduplication of Knowledge Gaps (cosine >= 0.85)
CREATE INDEX idx_gaps_embedding_hnsw
    ON knowledge_gaps USING hnsw (question_embedding vector_cosine_ops);

-- Operational indexes for Proposals, Notifications, Audit & Billing Quota Guard
CREATE INDEX idx_proposals_org_status
    ON change_proposals (org_id, status, document_id);

CREATE INDEX idx_notifications_recipient
    ON notifications (recipient_id, is_read, created_at DESC);

CREATE INDEX idx_audit_org_created
    ON audit_logs (org_id, created_at DESC);

CREATE INDEX idx_subscriptions_active
    ON subscriptions (org_id, status, current_period_end);
