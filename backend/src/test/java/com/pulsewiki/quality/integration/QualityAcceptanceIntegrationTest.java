package com.pulsewiki.quality.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.idp.service.DocumentIndexingService;
import com.pulsewiki.quality.dto.request.AutoTriageRequest;
import com.pulsewiki.quality.dto.response.AutoTriageResult;
import com.pulsewiki.quality.model.enums.ImpactLevel;
import com.pulsewiki.quality.model.enums.TriageLevel;
import com.pulsewiki.quality.service.AutoTriageService;
import com.pulsewiki.quality.service.ReviewReminderJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bộ kiểm thử nghiệm thu Phân hệ Quản trị Chất lượng Tri thức (KAN-45) trên PostgreSQL 16 + pgvector:
 * <ul>
 *   <li>{@code AT-06}: Chống duyệt Proposal nền cũ ({@code STALE} → {@code 409 PROPOSAL_STALE}), tái đối chiếu {@code recheck},
 *       và Optimistic Locking {@code lock_version} ({@code 409 DOC_LOCK_CONFLICT}).</li>
 *   <li>{@code AT-14}: Khung kiểm duyệt Auto-Triage 3 mức ({@code AUTO_APPROVE / QUICK_REVIEW / STRICT_REVIEW}).</li>
 *   <li>{@code UC-18 / UC-19}: Quét vòng đời tự động ({@code SCHEDULED → VERIFIED}, hết hạn → {@code ARCHIVED}, quá hạn rà soát → {@code NEEDS_REVIEW})
 *       và API Health Dashboard / Notifications / Knowledge Gaps.</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class QualityAcceptanceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AutoTriageService autoTriageService;

    @Autowired
    private ReviewReminderJob reviewReminderJob;

    @MockitoBean
    private DocumentIndexingService documentIndexingService;

    private UUID orgId;
    private UUID deptId;
    private UUID ownerId;
    private String ownerToken;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.execute("DELETE FROM notifications");
        jdbcTemplate.execute("DELETE FROM knowledge_gaps");
        jdbcTemplate.execute("DELETE FROM change_proposals");
        jdbcTemplate.execute("DELETE FROM document_chunks");
        jdbcTemplate.execute("DELETE FROM document_acl");
        jdbcTemplate.execute("UPDATE documents SET current_version_id = NULL");
        jdbcTemplate.execute("DELETE FROM document_versions");
        jdbcTemplate.execute("DELETE FROM documents");
        jdbcTemplate.execute("DELETE FROM user_departments");
        jdbcTemplate.execute("DELETE FROM users WHERE email LIKE 'qa-at-%'");
        jdbcTemplate.execute("DELETE FROM departments WHERE name LIKE 'QA AT %'");
        jdbcTemplate.execute("DELETE FROM organizations WHERE slug LIKE 'qa-at-%'");

        orgId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO organizations (id, name, slug, workspace_type, status) VALUES (?, 'QA AT Org', ?, 'ORGANIZATION', 'ACTIVE')",
                orgId, "qa-at-" + orgId.toString().substring(0, 8)
        );
        deptId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO departments (id, org_id, name) VALUES (?, ?, 'QA AT HR')", deptId, orgId);

        ownerId = UUID.randomUUID();
        String pwHash = passwordEncoder.encode("PulseWiki@2026");
        jdbcTemplate.update(
                "INSERT INTO users (id, org_id, email, password_hash, full_name, role, status) VALUES (?, ?, 'qa-at-owner@example.com', ?, 'QA Owner', 'COMPANY_ADMIN', 'ACTIVE')",
                ownerId, orgId, pwHash
        );
        jdbcTemplate.update("INSERT INTO user_departments (user_id, department_id) VALUES (?, ?)", ownerId, deptId);

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"qa-at-owner@example.com\",\"password\":\"PulseWiki@2026\"}"))
                .andExpect(status().isOk())
                .andReturn();
        ownerToken = objectMapper.readTree(loginRes.getResponse().getContentAsString()).path("accessToken").asText();

        when(documentIndexingService.indexOutsideTx(any(), any(), anyString()))
                .thenReturn(new DocumentIndexingService.IndexingOutcome(
                        com.pulsewiki.document.model.enums.IndexStatus.INDEXED, 1, "OK"
                ));
    }

    @Test
    void at06_shouldEnforceStaleProtectionRecheckAndOptimisticLocking() throws Exception {
        UUID docId = UUID.randomUUID();
        UUID v1Id = UUID.randomUUID();
        insertDocumentWithVersion(docId, v1Id, "Quy trình Hoàn ứng", "VERIFIED",
                "Hạn mức lưu trú 1.200.000 VNĐ/đêm.", null, null, null);

        UUID p1Id = insertProposal(docId, v1Id, "Hạn mức lưu trú 1.200.000 VNĐ/đêm.", "Hạn mức lưu trú 1.500.000 VNĐ/đêm.");
        UUID p2Id = insertProposal(docId, v1Id, "Hạn mức lưu trú 1.200.000 VNĐ/đêm.", "Hạn mức lưu trú 1.800.000 VNĐ/đêm.");
        UUID p3Id = insertProposal(docId, v1Id, "Hạn mức lưu trú 1.200.000 VNĐ/đêm.", "Hạn mức lưu trú 2.000.000 VNĐ/đêm.");

        // 1. Thử duyệt P3 với lockVersion cũ (99) -> 409 DOC_LOCK_CONFLICT
        mockMvc.perform(post("/api/v1/change-proposals/{id}/approve", p3Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedLockVersion\":99}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DOC_LOCK_CONFLICT"));

        // 2. Duyệt P1 thành công -> tạo v2, P1 APPROVED, P2 & P3 tự động chuyển STALE
        mockMvc.perform(post("/api/v1/change-proposals/{id}/approve", p1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedLockVersion\":0,\"reviewNote\":\"Phê duyệt P1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        String p2Status = jdbcTemplate.queryForObject(
                "SELECT status FROM change_proposals WHERE id = ?", String.class, p2Id
        );
        assertThat(p2Status).isEqualTo("STALE");

        // 3. Thử duyệt P2 khi đang STALE -> 409 PROPOSAL_STALE
        mockMvc.perform(post("/api/v1/change-proposals/{id}/approve", p2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("PROPOSAL_STALE"));

        // 4. Recheck P2 -> quay về PENDING với baseVersionId mới (v2)
        UUID v2Id = jdbcTemplate.queryForObject(
                "SELECT current_version_id FROM documents WHERE id = ?", UUID.class, docId
        );
        mockMvc.perform(post("/api/v1/change-proposals/{id}/recheck", p2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.baseVersionId").value(v2Id.toString()));
    }

    @Test
    void at14_shouldRouteThreeTriageLevelsAccurately() {
        String base = "# Quy định Công tác\n\n- Hạn mức khách sạn 1.500.000 VNĐ.\n- Nộp chứng từ trong 07 ngày.";
        String minorTypo = "# Quy định Công tác\n\n- Hạn mức khách sạn 1.500.000 VNĐ.\n- Nộp chứng từ trong 07 ngày (cập nhật chính tả).";
        String majorLimit = "# Quy định Công tác\n\n- Hạn mức khách sạn 2.000.000 VNĐ.\n- Nộp chứng từ trong 07 ngày.";

        AutoTriageResult autoApprove = autoTriageService.evaluate(new AutoTriageRequest(
                "Quy định Công tác", DocType.POLICY, deptId, SecurityLevel.PUBLIC_ORG,
                LocalDate.now(), minorTypo, base, false, PiiPolicy.MASK_BEFORE_AI
        ));
        assertThat(autoApprove.triageLevel()).isEqualTo(TriageLevel.AUTO_APPROVE);
        assertThat(autoApprove.passedCount()).isEqualTo(5);

        AutoTriageResult strictReview = autoTriageService.evaluate(new AutoTriageRequest(
                "Quy định Công tác", DocType.POLICY, deptId, SecurityLevel.PUBLIC_ORG,
                LocalDate.now(), majorLimit, base, false, PiiPolicy.MASK_BEFORE_AI
        ));
        assertThat(strictReview.triageLevel()).isEqualTo(TriageLevel.STRICT_REVIEW);
        assertThat(strictReview.impactLevel()).isEqualTo(ImpactLevel.MAJOR);

        AutoTriageResult quickReview = autoTriageService.evaluate(new AutoTriageRequest(
                "Quy định Mới", DocType.SOP, deptId, SecurityLevel.PUBLIC_ORG,
                LocalDate.now(), base, null, false, PiiPolicy.MASK_BEFORE_AI
        ));
        assertThat(quickReview.triageLevel()).isEqualTo(TriageLevel.QUICK_REVIEW);
    }

    @Test
    void uc18AndUc19_shouldRunLifecycleSweepAndUpdateHealthDashboard() throws Exception {
        UUID scheduledDoc = UUID.randomUUID();
        UUID scheduledVer = UUID.randomUUID();
        insertDocumentWithVersion(scheduledDoc, scheduledVer, "Tài liệu hẹn ngày", "SCHEDULED",
                "Nội dung hẹn ngày", LocalDate.now(), null, null);

        UUID expiredDoc = UUID.randomUUID();
        UUID expiredVer = UUID.randomUUID();
        insertDocumentWithVersion(expiredDoc, expiredVer, "Tài liệu hết hạn", "VERIFIED",
                "Nội dung hết hạn", LocalDate.now().minusDays(30), LocalDate.now().minusDays(1), null);
        jdbcTemplate.update(
                "INSERT INTO document_chunks (id, document_id, version_id, chunk_index, page_number, content) VALUES (?, ?, ?, 0, 1, 'chunk')",
                UUID.randomUUID(), expiredDoc, expiredVer
        );

        UUID overdueDoc = UUID.randomUUID();
        UUID overdueVer = UUID.randomUUID();
        insertDocumentWithVersion(overdueDoc, overdueVer, "Tài liệu quá hạn rà soát", "VERIFIED",
                "Nội dung cần rà soát", LocalDate.now().minusDays(100), null, java.time.OffsetDateTime.now().minusDays(1));

        reviewReminderJob.runDailyLifecycleSweep();

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM documents WHERE id = ?", String.class, scheduledDoc))
                .isEqualTo("VERIFIED");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM documents WHERE id = ?", String.class, expiredDoc))
                .isEqualTo("ARCHIVED");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM document_chunks WHERE document_id = ?", Integer.class, expiredDoc))
                .isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM documents WHERE id = ?", String.class, overdueDoc))
                .isEqualTo("NEEDS_REVIEW");

        mockMvc.perform(get("/api/v1/dashboard/health")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalActiveDocuments").value(2))
                .andExpect(jsonPath("$.verifiedDocuments").value(1))
                .andExpect(jsonPath("$.needsReviewCount").value(1));

        mockMvc.perform(get("/api/v1/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    private void insertDocumentWithVersion(
            UUID docId,
            UUID versionId,
            String title,
            String status,
            String content,
            LocalDate effectiveDate,
            LocalDate expiryDate,
            java.time.OffsetDateTime nextReviewAt
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO documents (
                    id, org_id, department_id, owner_id, current_version_id, title,
                    doc_type, status, security_level, ai_indexable, index_status,
                    effective_date, expiry_date, next_review_at
                ) VALUES (?, ?, ?, ?, NULL, ?, 'POLICY', ?, 'PUBLIC_ORG', TRUE, 'INDEXED', ?, ?, ?)
                """,
                docId, orgId, deptId, ownerId, title, status, effectiveDate, expiryDate, nextReviewAt
        );
        jdbcTemplate.update(
                """
                INSERT INTO document_versions (
                    id, document_id, version_number, version_label, version_status,
                    content_markdown, content_hash, created_by
                ) VALUES (?, ?, 1, 'v1.0', 'CURRENT', ?, ?, ?)
                """,
                versionId, docId, content, UUID.randomUUID().toString().replace("-", ""), ownerId
        );
        jdbcTemplate.update("UPDATE documents SET current_version_id = ? WHERE id = ?", versionId, docId);
    }

    private UUID insertProposal(UUID docId, UUID baseVersionId, String before, String after) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO change_proposals (
                    id, org_id, document_id, base_version_id, proposal_type,
                    reason, diff_before, diff_after, status
                ) VALUES (?, ?, ?, ?, 'CONFLICT', 'Cập nhật hạn mức', ?, ?, 'PENDING')
                """,
                id, orgId, docId, baseVersionId, before, after
        );
        return id;
    }
}
