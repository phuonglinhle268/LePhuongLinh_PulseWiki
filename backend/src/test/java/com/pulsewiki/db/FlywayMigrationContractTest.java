package com.pulsewiki.db;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract test verifying Flyway SQL migrations exist and satisfy SRS v3.0 P0 schema invariants.
 * Runs in every environment (even when Docker Desktop is stopped).
 */
class FlywayMigrationContractTest {

    private String readMigration(String filename) throws Exception {
        ClassPathResource res = new ClassPathResource("db/migration/" + filename);
        assertThat(res.exists())
                .as("Migration file must exist: db/migration/%s", filename)
                .isTrue();
        return new String(res.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }

    @Test
    void v1Schema_shouldDefineAll13P0TablesAndCriticalSecurityColumns() throws Exception {
        String sql = readMigration("V1__init_schema.sql");

        List<String> requiredTables = List.of(
                "plans", "subscriptions", "organizations", "departments",
                "users", "user_departments", "documents", "document_versions",
                "document_chunks", "change_proposals", "knowledge_gaps",
                "notifications", "audit_logs"
        );
        for (String table : requiredTables) {
            assertThat(sql)
                    .as("V1 schema must create table '%s'", table)
                    .containsIgnoringCase("CREATE TABLE " + table);
        }

        // Critical SRS v3.0 security, consistency & versioning columns
        assertThat(sql).containsIgnoringCase("token_version");
        assertThat(sql).containsIgnoringCase("ai_indexable");
        assertThat(sql).containsIgnoringCase("index_status");
        assertThat(sql).containsIgnoringCase("lock_version");
        assertThat(sql).containsIgnoringCase("version_label");
        assertThat(sql).containsIgnoringCase("version_status");
        assertThat(sql).containsIgnoringCase("triage_level");
        assertThat(sql).containsIgnoringCase("quality_scorecard_jsonb");
        assertThat(sql).containsIgnoringCase("base_version_id");
        assertThat(sql).containsIgnoringCase("max_storage_gb");
        assertThat(sql).containsIgnoringCase("vector(768)");
    }

    @Test
    void v2Indexes_shouldDefineHnswGinAndPreFilteringIndexes() throws Exception {
        String sql = readMigration("V2__indexes_and_fts.sql");

        assertThat(sql).containsIgnoringCase("idx_chunks_embedding_hnsw");
        assertThat(sql).containsIgnoringCase("USING hnsw");
        assertThat(sql).containsIgnoringCase("vector_cosine_ops");
        assertThat(sql).containsIgnoringCase("idx_chunks_tsv_gin");
        assertThat(sql).containsIgnoringCase("USING gin");
        assertThat(sql).containsIgnoringCase("idx_docs_rag_filter");
        assertThat(sql).containsIgnoringCase("idx_versions_hash");
        assertThat(sql).containsIgnoringCase("idx_gaps_embedding_hnsw");
    }

    @Test
    void v3Seed_shouldInclude3MockPlansTwoDemoOrgsAndVietnameseDocuments() throws Exception {
        String sql = readMigration("V3__seed_plans_and_demo_orgs.sql");

        // 3 Mock plans with TB-ready storage limits
        assertThat(sql).contains("'FREE'").contains("'PRO'").contains("'BUSINESS'");
        // 2 Isolated demo organizations for cross-tenant testing (AT-01)
        assertThat(sql).contains("'alpha-tech'").contains("'beta-corp'");
        // Version tracking seed (CURRENT + SUPERSEDED) & Vietnamese content
        assertThat(sql).contains("'CURRENT'").contains("'SUPERSEDED'");
        assertThat(sql).containsIgnoringCase("hoàn ứng");
    }
}
