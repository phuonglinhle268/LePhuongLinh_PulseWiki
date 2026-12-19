package com.pulsewiki.rag.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Kiểm thử tích hợp {@link KnowledgeGapRepository} trên PostgreSQL 16 + pgvector (KAN-37, UC-13):
 * xác minh gom nhóm câu hỏi tương đồng {@code cosine >= 0.85} chỉ trong phạm vi {@code org_id} & {@code status = 'OPEN'}.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class KnowledgeGapRepositoryIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    @Autowired
    private KnowledgeGapRepository knowledgeGapRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID orgA;
    private UUID orgB;
    private UUID deptA;
    private UUID userA;
    private UUID userB;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM knowledge_gaps");
        jdbcTemplate.execute("DELETE FROM users WHERE email LIKE 'gap-test-%'");
        jdbcTemplate.execute("DELETE FROM departments WHERE name LIKE 'Gap Test %'");
        jdbcTemplate.execute("DELETE FROM organizations WHERE slug LIKE 'gap-test-%'");

        orgA = UUID.randomUUID();
        orgB = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO organizations (id, name, slug, workspace_type, status) VALUES (?, 'Gap Org A', ?, 'ORGANIZATION', 'ACTIVE')",
                orgA, "gap-test-a-" + orgA.toString().substring(0, 8)
        );
        jdbcTemplate.update(
                "INSERT INTO organizations (id, name, slug, workspace_type, status) VALUES (?, 'Gap Org B', ?, 'ORGANIZATION', 'ACTIVE')",
                orgB, "gap-test-b-" + orgB.toString().substring(0, 8)
        );

        deptA = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO departments (id, org_id, name) VALUES (?, ?, 'Gap Test HR')", deptA, orgA);

        userA = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO users (id, org_id, email, password_hash, full_name, role, status) VALUES (?, ?, ?, 'hash', 'Gap User A', 'VIEWER', 'ACTIVE')",
                userA, orgA, "gap-test-a-" + userA.toString().substring(0, 8) + "@example.com"
        );
        userB = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO users (id, org_id, email, password_hash, full_name, role, status) VALUES (?, ?, ?, 'hash', 'Gap User B', 'VIEWER', 'ACTIVE')",
                userB, orgB, "gap-test-b-" + userB.toString().substring(0, 8) + "@example.com"
        );
    }

    @Test
    void shouldMergeSimilarOpenGapInSameOrgAndIsolateAcrossOrgsOrLowSimilarity() {
        float[] baseVec = vector(0, 1.0f, 1, 0.0f);
        UUID gapA = knowledgeGapRepository.insertOpenGap(orgA, deptA, "Chính sách gửi xe máy ở đâu?", baseVec, userA);

        // Org B có vector giống hệt nhưng khác org_id -> không được khớp sang Org A
        knowledgeGapRepository.insertOpenGap(orgB, null, "Gửi xe máy ở đâu?", baseVec, userB);

        // Vector tương đồng cao (cosine > 0.99 >= 0.85) trong Org A -> phải khớp đúng gapA
        float[] nearVec = vector(0, 0.99f, 1, 0.1f);
        Optional<UUID> matched = knowledgeGapRepository.findMostSimilarOpenGap(orgA, nearVec, 0.85d);
        assertThat(matched).contains(gapA);

        knowledgeGapRepository.incrementFrequency(gapA);
        Integer freq = jdbcTemplate.queryForObject("SELECT frequency FROM knowledge_gaps WHERE id = ?", Integer.class, gapA);
        assertThat(freq).isEqualTo(2);

        // Vector trực giao (cosine = 0.0 < 0.85) -> không khớp
        float[] orthogonalVec = vector(2, 1.0f, 3, 0.0f);
        assertThat(knowledgeGapRepository.findMostSimilarOpenGap(orgA, orthogonalVec, 0.85d)).isEmpty();
    }

    private static float[] vector(int idx1, float val1, int idx2, float val2) {
        float[] v = new float[768];
        v[idx1] = val1;
        v[idx2] = val2;
        return v;
    }
}
