package com.pulsewiki.db;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Full PostgreSQL 16 + pgvector Testcontainers integration harness for Flyway migrations (KAN-13).
 * Automatically runs in CI and locally whenever Docker daemon is active.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class MigrationIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void flywayMigrations_shouldCreateAllTablesExtensionsIndexesAndSeedData() {
        Boolean hasVector = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'vector')",
                Boolean.class
        );
        assertThat(hasVector).isTrue();

        Integer tableCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables " +
                        "WHERE table_schema = 'public' AND table_name IN (" +
                        "'plans','subscriptions','organizations','departments','users','user_departments'," +
                        "'documents','document_versions','document_chunks','change_proposals'," +
                        "'knowledge_gaps','notifications','audit_logs')",
                Integer.class
        );
        assertThat(tableCount).isEqualTo(13);

        Integer planCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plans", Integer.class);
        assertThat(planCount).isGreaterThanOrEqualTo(3);

        Integer orgCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM organizations", Integer.class);
        assertThat(orgCount).isGreaterThanOrEqualTo(2);

        Integer hnswIndexCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_indexes WHERE indexname = 'idx_chunks_embedding_hnsw'",
                Integer.class
        );
        assertThat(hnswIndexCount).isEqualTo(1);
    }
}
