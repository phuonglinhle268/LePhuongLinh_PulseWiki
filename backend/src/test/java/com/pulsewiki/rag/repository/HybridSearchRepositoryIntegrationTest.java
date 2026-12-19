package com.pulsewiki.rag.repository;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.rag.dto.request.HybridSearchFilter;
import com.pulsewiki.rag.dto.request.RagPermissionContext;
import com.pulsewiki.rag.dto.response.HybridSearchCandidate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Kiểm thử tích hợp {@link HybridSearchRepository} trực tiếp trên PostgreSQL 16 + pgvector (KAN-34).
 *
 * <p>Xác minh nghiêm ngặt quy tắc {@code BR-M4-01} & {@code BR-SEC-01}:
 * cả Full-Text Search ({@code tsvector}) và Vector Search ({@code pgvector <=>})
 * đều áp dụng cùng mệnh đề {@code WHERE} lọc {@code org_id}, quyền đọc, phiên bản {@code CURRENT},
 * {@code ai_indexable = TRUE}, {@code index_status = 'INDEXED'}, {@code deleted_at IS NULL} và ngày hiệu lực.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class HybridSearchRepositoryIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    @Autowired
    private HybridSearchRepository hybridSearchRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID orgA;
    private UUID orgB;
    private UUID deptHrA;
    private UUID deptEngA;
    private UUID deptHrB;
    private UUID userHrA;
    private UUID userEngA;
    private UUID adminA;

    private float[] queryVector;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM change_proposals");
        jdbcTemplate.execute("DELETE FROM document_chunks");
        jdbcTemplate.execute("DELETE FROM document_acl");
        jdbcTemplate.execute("UPDATE documents SET current_version_id = NULL");
        jdbcTemplate.execute("DELETE FROM document_versions");
        jdbcTemplate.execute("DELETE FROM documents");
        jdbcTemplate.execute("DELETE FROM user_departments");
        jdbcTemplate.execute("DELETE FROM users WHERE email LIKE 'rag-test-%'");
        jdbcTemplate.execute("DELETE FROM departments WHERE name LIKE 'RAG Test %'");
        jdbcTemplate.execute("DELETE FROM organizations WHERE slug LIKE 'rag-test-%'");

        orgA = UUID.randomUUID();
        orgB = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO organizations (id, name, slug, workspace_type, status) VALUES (?, 'RAG Org A', ?, 'ORGANIZATION', 'ACTIVE')",
                orgA, "rag-test-a-" + orgA.toString().substring(0, 8)
        );
        jdbcTemplate.update(
                "INSERT INTO organizations (id, name, slug, workspace_type, status) VALUES (?, 'RAG Org B', ?, 'ORGANIZATION', 'ACTIVE')",
                orgB, "rag-test-b-" + orgB.toString().substring(0, 8)
        );

        deptHrA = insertDepartment(orgA, "RAG Test HR A");
        deptEngA = insertDepartment(orgA, "RAG Test Eng A");
        deptHrB = insertDepartment(orgB, "RAG Test HR B");

        userHrA = insertUser(orgA, "rag-test-hr-a@example.com", "VIEWER");
        userEngA = insertUser(orgA, "rag-test-eng-a@example.com", "EDITOR");
        adminA = insertUser(orgA, "rag-test-admin-a@example.com", "COMPANY_ADMIN");

        queryVector = unitVector(0, 1.0f);
    }

    @Test
    void shouldRejectSystemAdminFromHybridSearch() {
        RagPermissionContext sysAdmin = new RagPermissionContext(
                null,
                UUID.randomUUID(),
                Role.SYSTEM_ADMIN,
                Set.of()
        );

        assertThatThrownBy(() -> hybridSearchRepository.searchFullText(sysAdmin, "nghỉ phép", HybridSearchFilter.empty(), 20))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> hybridSearchRepository.searchVector(sysAdmin, queryVector, HybridSearchFilter.empty(), 20))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void shouldEnforceMultiTenantAndSecurityLevelPreFilteringAcrossFtsAndVector() {
        // 1. PUBLIC_ORG trong Org A -> mọi user Org A đều thấy
        UUID docPublic = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Chính sách nghỉ phép chung",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                true, null, null, null,
                "Quy định nghỉ phép năm 12 ngày cho toàn công ty.",
                unitVector(0, 0.99f)
        );

        // 2. DEPARTMENT (HR A) -> userHrA thấy, userEngA KHÔNG thấy
        UUID docDeptHr = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Quy trình tính thưởng phòng nhân sự",
                DocType.SOP, DocumentStatus.NEEDS_REVIEW, SecurityLevel.DEPARTMENT,
                true, null, null, null,
                "Quy định nghỉ phép và thưởng nội bộ phòng nhân sự.",
                unitVector(0, 0.98f)
        );

        // 3. RESTRICTED (owner userHrA, chia sẻ ACL USER cho userEngA) -> cả hai đều thấy
        UUID docRestrictedShared = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Hợp đồng bảo mật chia sẻ kỹ thuật",
                DocType.CONTRACT, DocumentStatus.CONFLICT, SecurityLevel.RESTRICTED,
                true, null, null, null,
                "Chính sách nghỉ phép đặc biệt trong hợp đồng bảo mật.",
                unitVector(0, 0.97f)
        );
        jdbcTemplate.update(
                "INSERT INTO document_acl (document_id, grantee_type, grantee_id, permission) VALUES (?, 'USER', ?, 'READ')",
                docRestrictedShared, userEngA
        );

        // 4. RESTRICTED không chia sẻ -> userEngA KHÔNG thấy
        UUID docRestrictedPrivate = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Tài liệu lương mật",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.RESTRICTED,
                true, null, null, null,
                "Chính sách nghỉ phép dành riêng cho ban giám đốc.",
                unitVector(0, 0.96f)
        );

        // 5. PUBLIC_ORG nhưng thuộc Org B -> không bao giờ rò rỉ sang Org A
        UUID docOrgB = insertIndexedDoc(
                orgB, deptHrB, insertUser(orgB, "rag-test-hr-b@example.com", "COMPANY_ADMIN"),
                "Chính sách nghỉ phép Org B",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                true, null, null, null,
                "Chính sách nghỉ phép của tổ chức B.",
                unitVector(0, 1.0f)
        );

        RagPermissionContext engContext = new RagPermissionContext(orgA, userEngA, Role.EDITOR, Set.of(deptEngA));
        List<HybridSearchCandidate> ftsEng = hybridSearchRepository.searchFullText(engContext, "nghỉ phép", HybridSearchFilter.empty(), 20);
        List<HybridSearchCandidate> vecEng = hybridSearchRepository.searchVector(engContext, queryVector, HybridSearchFilter.empty(), 20);

        assertThat(ftsEng).extracting(HybridSearchCandidate::documentId)
                .containsExactlyInAnyOrder(docPublic, docRestrictedShared)
                .doesNotContain(docDeptHr, docRestrictedPrivate, docOrgB);

        assertThat(vecEng).extracting(HybridSearchCandidate::documentId)
                .containsExactlyInAnyOrder(docPublic, docRestrictedShared)
                .doesNotContain(docDeptHr, docRestrictedPrivate, docOrgB);

        // COMPANY_ADMIN Org A thấy toàn bộ tài liệu hợp lệ của Org A, nhưng KHÔNG thấy Org B
        RagPermissionContext adminContext = new RagPermissionContext(orgA, adminA, Role.COMPANY_ADMIN, Set.of());
        List<HybridSearchCandidate> vecAdmin = hybridSearchRepository.searchVector(adminContext, queryVector, HybridSearchFilter.empty(), 20);

        assertThat(vecAdmin).extracting(HybridSearchCandidate::documentId)
                .containsExactlyInAnyOrder(docPublic, docDeptHr, docRestrictedShared, docRestrictedPrivate)
                .doesNotContain(docOrgB);
    }

    @Test
    void shouldExcludeSupersededDraftDeletedNonIndexableAndOutOfDateDocuments() {
        // Tài liệu hợp lệ duy nhất
        UUID validDoc = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Chính sách làm việc từ xa",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                true, LocalDate.now().minusDays(1), LocalDate.now().plusDays(10), null,
                "Quy định làm việc từ xa 2 ngày mỗi tuần.",
                unitVector(0, 0.99f)
        );
        // Thêm chunk của phiên bản SUPERSEDED vào cùng tài liệu hợp lệ -> phải bị loại trừ
        UUID supersededVersionId = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO document_versions (id, document_id, version_number, version_label, version_status, content_markdown, content_hash, created_by)
                VALUES (?, ?, 0, 'v0.9', 'SUPERSEDED', 'Nội dung cũ', ?, ?)
                """,
                supersededVersionId, validDoc, UUID.randomUUID().toString().replace("-", ""), userHrA
        );
        insertChunk(validDoc, supersededVersionId, 0, "Nội dung phiên bản cũ làm việc từ xa.", unitVector(0, 1.0f));

        // Các tài liệu không hợp lệ
        UUID draftDoc = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Nháp làm việc từ xa",
                DocType.POLICY, DocumentStatus.DRAFT, SecurityLevel.PUBLIC_ORG,
                true, null, null, null,
                "Bản nháp làm việc từ xa.",
                unitVector(0, 0.99f)
        );
        UUID archivedDoc = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Lưu trữ làm việc từ xa",
                DocType.POLICY, DocumentStatus.ARCHIVED, SecurityLevel.PUBLIC_ORG,
                true, null, null, null,
                "Tài liệu lưu trữ làm việc từ xa.",
                unitVector(0, 0.99f)
        );
        UUID deletedDoc = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Đã xóa làm việc từ xa",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                true, null, null, java.time.OffsetDateTime.now(),
                "Tài liệu đã xóa làm việc từ xa.",
                unitVector(0, 0.99f)
        );
        UUID noAiDoc = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Cấm AI làm việc từ xa",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                false, null, null, null,
                "Tài liệu cấm AI làm việc từ xa.",
                unitVector(0, 0.99f)
        );
        UUID futureDoc = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Chưa hiệu lực làm việc từ xa",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                true, LocalDate.now().plusDays(2), null, null,
                "Tài liệu chưa có hiệu lực làm việc từ xa.",
                unitVector(0, 0.99f)
        );
        UUID expiredDoc = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Hết hạn làm việc từ xa",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                true, LocalDate.now().minusDays(10), LocalDate.now().minusDays(1), null,
                "Tài liệu hết hạn làm việc từ xa.",
                unitVector(0, 0.99f)
        );

        RagPermissionContext context = new RagPermissionContext(orgA, userHrA, Role.VIEWER, Set.of(deptHrA));

        List<HybridSearchCandidate> fts = hybridSearchRepository.searchFullText(context, "làm việc từ xa", HybridSearchFilter.empty(), 20);
        List<HybridSearchCandidate> vec = hybridSearchRepository.searchVector(context, queryVector, HybridSearchFilter.empty(), 20);

        assertThat(fts).hasSize(1);
        assertThat(fts.get(0).documentId()).isEqualTo(validDoc);
        assertThat(fts.get(0).versionLabel()).isEqualTo("v1.0");
        assertThat(fts.get(0).rank()).isEqualTo(1);
        assertThat(fts.get(0).score()).isPositive();

        assertThat(vec).hasSize(1);
        assertThat(vec.get(0).documentId()).isEqualTo(validDoc);
        assertThat(vec.get(0).versionLabel()).isEqualTo("v1.0");
        assertThat(vec.get(0).rank()).isEqualTo(1);
        assertThat(vec.get(0).score()).isGreaterThan(0.9d);

        assertThat(vec).extracting(HybridSearchCandidate::documentId)
                .doesNotContain(draftDoc, archivedDoc, deletedDoc, noAiDoc, futureDoc, expiredDoc);
    }

    @Test
    void shouldApplyOptionalDepartmentAndDocTypeFilters() {
        UUID hrPolicy = insertIndexedDoc(
                orgA, deptHrA, userHrA, "Chính sách onboarding nhân sự",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                true, null, null, null,
                "Hướng dẫn onboarding nhân sự mới.",
                unitVector(0, 0.95f)
        );
        UUID engSop = insertIndexedDoc(
                orgA, deptEngA, userEngA, "Quy trình onboarding kỹ thuật",
                DocType.SOP, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                true, null, null, null,
                "Hướng dẫn onboarding hệ thống kỹ thuật.",
                unitVector(0, 0.96f)
        );

        RagPermissionContext context = new RagPermissionContext(orgA, userHrA, Role.VIEWER, Set.of(deptHrA));
        HybridSearchFilter filter = new HybridSearchFilter(deptEngA, DocType.SOP);

        List<HybridSearchCandidate> fts = hybridSearchRepository.searchFullText(context, "onboarding", filter, 20);
        List<HybridSearchCandidate> vec = hybridSearchRepository.searchVector(context, queryVector, filter, 20);

        assertThat(fts).extracting(HybridSearchCandidate::documentId).containsExactly(engSop).doesNotContain(hrPolicy);
        assertThat(vec).extracting(HybridSearchCandidate::documentId).containsExactly(engSop).doesNotContain(hrPolicy);
    }

    private UUID insertDepartment(UUID orgId, String name) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO departments (id, org_id, name) VALUES (?, ?, ?)",
                id, orgId, name
        );
        return id;
    }

    private UUID insertUser(UUID orgId, String email, String role) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO users (id, org_id, email, password_hash, full_name, role, status)
                VALUES (?, ?, ?, 'hash', 'Test User', ?, 'ACTIVE')
                """,
                id, orgId, email, role
        );
        return id;
    }

    private UUID insertIndexedDoc(
            UUID orgId,
            UUID departmentId,
            UUID ownerId,
            String title,
            DocType docType,
            DocumentStatus status,
            SecurityLevel securityLevel,
            boolean aiIndexable,
            LocalDate effectiveDate,
            LocalDate expiryDate,
            java.time.OffsetDateTime deletedAt,
            String chunkContent,
            float[] embedding
    ) {
        UUID docId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();

        jdbcTemplate.update(
                """
                INSERT INTO documents (
                    id, org_id, department_id, owner_id, current_version_id, title,
                    doc_type, status, security_level, ai_indexable, index_status,
                    effective_date, expiry_date, deleted_at
                ) VALUES (?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, 'INDEXED', ?, ?, ?)
                """,
                docId, orgId, departmentId, ownerId, title,
                docType.name(), status.name(), securityLevel.name(), aiIndexable,
                effectiveDate, expiryDate, deletedAt
        );

        jdbcTemplate.update(
                """
                INSERT INTO document_versions (
                    id, document_id, version_number, version_label, version_status,
                    content_markdown, content_hash, created_by
                ) VALUES (?, ?, 1, 'v1.0', 'CURRENT', ?, ?, ?)
                """,
                versionId, docId, chunkContent, UUID.randomUUID().toString().replace("-", ""), ownerId
        );

        jdbcTemplate.update("UPDATE documents SET current_version_id = ? WHERE id = ?", versionId, docId);
        insertChunk(docId, versionId, 0, chunkContent, embedding);
        return docId;
    }

    private void insertChunk(UUID docId, UUID versionId, int chunkIndex, String content, float[] embedding) {
        jdbcTemplate.update(
                """
                INSERT INTO document_chunks (id, document_id, version_id, chunk_index, page_number, section_title, content, embedding)
                VALUES (?, ?, ?, ?, 1, 'Mục 1', ?, ?::vector)
                """,
                UUID.randomUUID(), docId, versionId, chunkIndex, content, toPgVectorLiteral(embedding)
        );
    }

    private static float[] unitVector(int hotIndex, float value) {
        float[] vec = new float[768];
        vec[hotIndex] = value;
        return vec;
    }

    private static String toPgVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 10 + 2);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.US, "%.6f", vector[i]));
        }
        sb.append(']');
        return sb.toString();
    }
}
