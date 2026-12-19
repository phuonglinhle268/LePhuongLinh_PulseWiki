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
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test cho {@link HybridSearchRepository} (KAN-34):
 * xác minh ràng buộc {@code BR-SEC-01}, {@code BR-M4-01} trong SQL được tạo,
 * xử lý đầu vào rỗng và gán thứ hạng {@code rank} cho từng ứng viên.
 */
@ExtendWith(MockitoExtension.class)
class HybridSearchRepositoryTest {

    @Mock
    private NamedParameterJdbcTemplate jdbcTemplate;

    private HybridSearchRepository repository;

    private RagPermissionContext companyUser;

    @BeforeEach
    void setUp() {
        repository = new HybridSearchRepository(jdbcTemplate);
        companyUser = new RagPermissionContext(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Role.EDITOR,
                Set.of(UUID.randomUUID())
        );
    }

    @Test
    void shouldRejectSystemAdminOnFtsAndVector() {
        RagPermissionContext sysAdmin = new RagPermissionContext(null, UUID.randomUUID(), Role.SYSTEM_ADMIN, Set.of());

        assertThatThrownBy(() -> repository.searchFullText(sysAdmin, "nghỉ phép", HybridSearchFilter.empty(), 20))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> repository.searchVector(sysAdmin, new float[]{1.0f}, HybridSearchFilter.empty(), 20))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void shouldReturnEmptyWithoutQueryingWhenInputIsBlankOrEmptyVector() {
        assertThat(repository.searchFullText(companyUser, "   ", HybridSearchFilter.empty(), 20)).isEmpty();
        assertThat(repository.searchFullText(companyUser, null, HybridSearchFilter.empty(), 20)).isEmpty();
        assertThat(repository.searchVector(companyUser, null, HybridSearchFilter.empty(), 20)).isEmpty();
        assertThat(repository.searchVector(companyUser, new float[0], HybridSearchFilter.empty(), 20)).isEmpty();

        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldIncludeSharedPreFilteringClausesAndAssignRanksForFts() {
        HybridSearchCandidate c1 = candidate("Tài liệu A", 0.91);
        HybridSearchCandidate c2 = candidate("Tài liệu B", 0.62);
        when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(List.of(c1, c2));

        UUID filterDept = UUID.randomUUID();
        List<HybridSearchCandidate> results = repository.searchFullText(
                companyUser,
                "chính sách nghỉ phép",
                new HybridSearchFilter(filterDept, DocType.POLICY),
                20
        );

        assertThat(results).hasSize(2);
        assertThat(results.get(0).rank()).isEqualTo(1);
        assertThat(results.get(1).rank()).isEqualTo(2);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<MapSqlParameterSource> paramsCaptor = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(jdbcTemplate).query(sqlCaptor.capture(), paramsCaptor.capture(), any(RowMapper.class));

        String sql = sqlCaptor.getValue();
        assertThat(sql)
                .contains("d.org_id = :orgId")
                .contains("d.deleted_at IS NULL")
                .contains("d.ai_indexable = TRUE")
                .contains("d.index_status = 'INDEXED'")
                .contains("dv.version_status = 'CURRENT'")
                .contains("d.security_level = 'PUBLIC_ORG'")
                .contains("document_acl")
                .contains("ts_rank_cd");

        MapSqlParameterSource params = paramsCaptor.getValue();
        assertThat(params.getValue("orgId")).isEqualTo(companyUser.orgId());
        assertThat(params.getValue("filterDepartmentId")).isEqualTo(filterDept);
        assertThat(params.getValue("filterDocType")).isEqualTo("POLICY");
        assertThat(params.getValue("limit")).isEqualTo(20);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldIncludeSharedPreFilteringClausesAndPgVectorLiteralForVectorSearch() {
        HybridSearchCandidate c1 = candidate("Tài liệu Vector", 0.88);
        when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(List.of(c1));

        List<HybridSearchCandidate> results = repository.searchVector(
                companyUser,
                new float[]{0.5f, 0.25f, 0.0f},
                HybridSearchFilter.empty(),
                15
        );

        assertThat(results).hasSize(1);
        assertThat(results.get(0).rank()).isEqualTo(1);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<MapSqlParameterSource> paramsCaptor = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(jdbcTemplate).query(sqlCaptor.capture(), paramsCaptor.capture(), any(RowMapper.class));

        String sql = sqlCaptor.getValue();
        assertThat(sql)
                .contains("d.org_id = :orgId")
                .contains("d.deleted_at IS NULL")
                .contains("d.ai_indexable = TRUE")
                .contains("d.index_status = 'INDEXED'")
                .contains("dv.version_status = 'CURRENT'")
                .contains("dc.embedding <=>");

        MapSqlParameterSource params = paramsCaptor.getValue();
        assertThat(params.getValue("queryVector")).isEqualTo("[0.500000,0.250000,0.000000]");
        assertThat(params.getValue("limit")).isEqualTo(15);
    }

    private static HybridSearchCandidate candidate(String title, double score) {
        return new HybridSearchCandidate(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                0,
                1,
                "Mục 1",
                "Nội dung mẫu",
                title,
                DocType.POLICY,
                DocumentStatus.VERIFIED,
                SecurityLevel.PUBLIC_ORG,
                "v1.0",
                score,
                0
        );
    }
}
