package com.pulsewiki.rag.service;

import com.pulsewiki.audit.dto.response.OutputGuardrailResult;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.idp.service.GeminiClient;
import com.pulsewiki.rag.dto.request.RagAskRequest;
import com.pulsewiki.rag.dto.response.HybridSearchCandidate;
import com.pulsewiki.rag.dto.response.RagAskResponse;
import com.pulsewiki.rag.dto.response.RerankedCandidate;
import com.pulsewiki.rag.dto.response.RrfCandidate;
import com.pulsewiki.rag.repository.HybridSearchRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test cho {@link RagService} (KAN-36):
 * - Chặn {@code SYSTEM_ADMIN} ({@code 403 AUTH_FORBIDDEN}).
 * - Chạy Hybrid Search -> RRF -> Rerank -> Gemini LLM -> Output PII Guardrail -> trừ quota & ghi Audit Log.
 * - Gắn cảnh báo khi nguồn đang {@code NEEDS_REVIEW} hoặc {@code CONFLICT}.
 * - Trả thông báo thiếu nguồn khi 0 đoạn đạt ngưỡng Rerank.
 * - Tự động fallback sang Keyword FTS khi hết quota AI hoặc Embedding/Rerank/Gemini lỗi ({@code fallbackMode = "FTS"}).
 */
@ExtendWith(MockitoExtension.class)
class RagServiceTest {

    @Mock
    private HybridSearchRepository hybridSearchRepository;
    @Mock
    private RrfFusionService rrfFusionService;
    @Mock
    private RerankClient rerankClient;
    @Mock
    private GeminiClient geminiClient;
    @Mock
    private PiiScannerService piiScannerService;
    @Mock
    private AuditEventService auditEventService;
    @Mock
    private OrgQuotaService orgQuotaService;
    @Mock
    private KnowledgeGapService knowledgeGapService;
    @Mock
    private JdbcTemplate jdbcTemplate;

    private RagService ragService;
    private UserPrincipal userPrincipal;

    @BeforeEach
    void setUp() {
        ragService = new RagService(
                hybridSearchRepository,
                rrfFusionService,
                rerankClient,
                geminiClient,
                piiScannerService,
                auditEventService,
                orgQuotaService,
                knowledgeGapService,
                jdbcTemplate
        );
        userPrincipal = new UserPrincipal(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "user@alphatech.vn",
                "Nhân viên Alpha",
                Role.VIEWER,
                1,
                Set.of(UUID.randomUUID())
        );

        lenient().when(orgQuotaService.getQuotaLimits(any()))
                .thenReturn(new OrgQuotaLimits("PRO", 50, 10, 500, 500, 200));
        lenient().when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(UUID.class)))
                .thenReturn(10);
        lenient().when(piiScannerService.filterLlmOutput(anyString()))
                .thenAnswer(inv -> new OutputGuardrailResult(false, inv.getArgument(0), List.of()));
    }

    @Test
    void ask_shouldRejectSystemAdmin() {
        UserPrincipal sysAdmin = new UserPrincipal(
                UUID.randomUUID(), null, "sys@pulsewiki.vn", "SysAdmin", Role.SYSTEM_ADMIN, 1, Set.of()
        );

        assertThatThrownBy(() -> ragService.ask(sysAdmin, new RagAskRequest("Nghỉ phép năm?", null, null)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void ask_shouldRunFullHybridRagApplyOutputGuardrailAndAddStatusWarning() {
        HybridSearchCandidate c1 = candidate("Chính sách nghỉ phép", DocumentStatus.NEEDS_REVIEW, "Được nghỉ 12 ngày/năm.");
        RrfCandidate rrf1 = new RrfCandidate(c1, 0.032, 1, 1);
        RerankedCandidate reranked1 = new RerankedCandidate(rrf1, 0.89);

        when(hybridSearchRepository.searchFullText(any(), anyString(), any(), anyInt())).thenReturn(List.of(c1));
        when(geminiClient.embedQuery(anyString())).thenReturn(new float[]{0.1f, 0.2f});
        when(hybridSearchRepository.searchVector(any(), any(), any(), anyInt())).thenReturn(List.of(c1));
        when(rrfFusionService.fuse(anyList(), anyList(), eq(60), eq(15))).thenReturn(List.of(rrf1));
        when(rerankClient.rerank(anyString(), anyList(), eq(0.45d), eq(5))).thenReturn(List.of(reranked1));
        when(geminiClient.generateRagAnswer(anyString(), anyString()))
                .thenReturn("Nhân viên được nghỉ 12 ngày/năm [1]. CCCD: 079099001234.");
        when(piiScannerService.filterLlmOutput("Nhân viên được nghỉ 12 ngày/năm [1]. CCCD: 079099001234."))
                .thenReturn(new OutputGuardrailResult(true, "Nhân viên được nghỉ 12 ngày/năm [1]. CCCD: [REDACTED_CCCD].", List.of()));

        RagAskResponse response = ragService.ask(userPrincipal, new RagAskRequest("Nghỉ phép năm bao nhiêu ngày?", null, null));

        assertThat(response.fallbackMode()).isNull();
        assertThat(response.hasSufficientEvidence()).isTrue();
        assertThat(response.answer()).contains("[REDACTED_CCCD]").doesNotContain("079099001234");
        assertThat(response.citations()).hasSize(1);
        assertThat(response.citations().get(0).index()).isEqualTo(1);
        assertThat(response.citations().get(0).status()).isEqualTo(DocumentStatus.NEEDS_REVIEW);
        assertThat(response.citations().get(0).statusWarning()).isNotBlank();

        verify(jdbcTemplate).update(anyString(), eq(userPrincipal.orgId()));
        verify(auditEventService).record(eq(userPrincipal.orgId()), eq(userPrincipal.userId()), eq("AI_QUERY"), eq("RAG_QUERY"), any(), any());
    }

    @Test
    void ask_shouldReturnInsufficientEvidenceWhenZeroChunksPassRerank() {
        HybridSearchCandidate c1 = candidate("Tài liệu khác", DocumentStatus.VERIFIED, "Nội dung không liên quan.");
        RrfCandidate rrf1 = new RrfCandidate(c1, 0.016, 1, null);

        when(hybridSearchRepository.searchFullText(any(), anyString(), any(), anyInt())).thenReturn(List.of(c1));
        when(geminiClient.embedQuery(anyString())).thenReturn(new float[]{0.1f});
        when(hybridSearchRepository.searchVector(any(), any(), any(), anyInt())).thenReturn(List.of());
        when(rrfFusionService.fuse(anyList(), anyList(), eq(60), eq(15))).thenReturn(List.of(rrf1));
        when(rerankClient.rerank(anyString(), anyList(), eq(0.45d), eq(5))).thenReturn(List.of());

        UUID expectedGapId = UUID.randomUUID();
        when(knowledgeGapService.recordOrMergeGap(any(), any(), eq("Chính sách gửi xe máy?"), any()))
                .thenReturn(expectedGapId);

        RagAskResponse response = ragService.ask(userPrincipal, new RagAskRequest("Chính sách gửi xe máy?", null, null));

        assertThat(response.hasSufficientEvidence()).isFalse();
        assertThat(response.fallbackMode()).isNull();
        assertThat(response.knowledgeGapId()).isEqualTo(expectedGapId);
        assertThat(response.citations()).isEmpty();
        verify(geminiClient, never()).generateRagAnswer(anyString(), anyString());
    }

    @Test
    void ask_shouldFallbackToFtsWhenAiQuotaExhaustedOrAiServiceUnavailable() {
        HybridSearchCandidate c1 = candidate("Quy định nghỉ phép", DocumentStatus.VERIFIED, "Nghỉ phép năm 12 ngày.");
        when(hybridSearchRepository.searchFullText(any(), anyString(), any(), anyInt())).thenReturn(List.of(c1));

        // Trường hợp 1: Hết quota AI
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(UUID.class))).thenReturn(200);
        RagAskResponse quotaFallback = ragService.ask(userPrincipal, new RagAskRequest("nghỉ phép", null, null));

        assertThat(quotaFallback.fallbackMode()).isEqualTo("FTS");
        assertThat(quotaFallback.hasSufficientEvidence()).isTrue();
        assertThat(quotaFallback.citations()).hasSize(1);
        verify(geminiClient, never()).embedQuery(anyString());

        // Trường hợp 2: Còn quota nhưng Gemini Embedding lỗi 503
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(UUID.class))).thenReturn(5);
        when(geminiClient.embedQuery(anyString()))
                .thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE", "AI offline"));

        RagAskResponse aiErrorFallback = ragService.ask(userPrincipal, new RagAskRequest("nghỉ phép", null, null));

        assertThat(aiErrorFallback.fallbackMode()).isEqualTo("FTS");
        assertThat(aiErrorFallback.hasSufficientEvidence()).isTrue();
        assertThat(aiErrorFallback.citations()).hasSize(1);
    }

    private static HybridSearchCandidate candidate(String title, DocumentStatus status, String content) {
        return new HybridSearchCandidate(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                0, 1, "Mục 1", content, title,
                DocType.POLICY, status, SecurityLevel.PUBLIC_ORG,
                "v1.0", 0.85d, 1
        );
    }
}
