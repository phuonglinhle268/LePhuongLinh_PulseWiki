package com.pulsewiki.document.service;

import com.pulsewiki.audit.dto.response.OutputGuardrailResult;
import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.model.enums.PiiActionTaken;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.response.DocumentAiSummaryResponse;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.entity.DocumentVersionEntity;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.document.model.enums.VersionStatus;
import com.pulsewiki.document.repository.DocumentVersionRepository;
import com.pulsewiki.idp.service.GeminiClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test cho {@link DocumentSummaryService} (KAN-39, UC-14):
 * - Chặn khi {@code ai_indexable = false} ({@code 403 AUTH_FORBIDDEN}).
 * - Trả ngay cache {@code ai_summary} không tốn quota và không gọi Gemini.
 * - Khi chưa có cache: kiểm tra quota, che mờ PII trước khi gọi Gemini, lưu cache & trừ quota.
 */
@ExtendWith(MockitoExtension.class)
class DocumentSummaryServiceTest {

    @Mock
    private DocumentAccessService documentAccessService;
    @Mock
    private DocumentVersionRepository documentVersionRepository;
    @Mock
    private GeminiClient geminiClient;
    @Mock
    private PiiScannerService piiScannerService;
    @Mock
    private OrgQuotaService orgQuotaService;
    @Mock
    private AuditEventService auditEventService;
    @Mock
    private JdbcTemplate jdbcTemplate;

    private DocumentSummaryService service;
    private UserPrincipal principal;
    private UUID orgId;
    private UUID docId;
    private UUID versionId;

    @BeforeEach
    void setUp() {
        service = new DocumentSummaryService(
                documentAccessService,
                documentVersionRepository,
                geminiClient,
                piiScannerService,
                orgQuotaService,
                auditEventService,
                jdbcTemplate
        );
        orgId = UUID.randomUUID();
        docId = UUID.randomUUID();
        versionId = UUID.randomUUID();
        principal = new UserPrincipal(
                UUID.randomUUID(), orgId, "viewer@alpha.vn", "Viewer", Role.VIEWER, 1, Set.of()
        );

        lenient().when(documentAccessService.requireCompanyOrgId(principal)).thenReturn(orgId);
        lenient().when(orgQuotaService.getQuotaLimits(orgId))
                .thenReturn(new OrgQuotaLimits("PRO", 50, 10, 500, 500, 200));
        lenient().when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), eq(orgId)))
                .thenReturn(5);
    }

    @Test
    void summarize_shouldRejectWhenAiIndexableIsFalse() {
        DocumentEntity doc = doc(false);
        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);

        assertThatThrownBy(() -> service.summarize(principal, docId, null))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(geminiClient, documentVersionRepository);
    }

    @Test
    void summarize_shouldReturnCachedSummaryWithoutCallingGeminiOrQuota() {
        DocumentEntity doc = doc(true);
        DocumentVersionEntity version = version("Nội dung dài...", "Tóm tắt đã cache sẵn.");
        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);
        when(documentVersionRepository.findByIdAndDocumentId(versionId, docId)).thenReturn(Optional.of(version));

        DocumentAiSummaryResponse response = service.summarize(principal, docId, null);

        assertThat(response.cached()).isTrue();
        assertThat(response.summary()).isEqualTo("Tóm tắt đã cache sẵn.");
        verifyNoInteractions(geminiClient, orgQuotaService);
    }

    @Test
    void summarize_shouldSanitizePiiCallGeminiCacheAndIncrementQuota() {
        DocumentEntity doc = doc(true);
        DocumentVersionEntity version = version("Quy trình công tác. SĐT 0901234567.", null);
        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);
        when(documentVersionRepository.findByIdAndDocumentId(versionId, docId)).thenReturn(Optional.of(version));
        when(piiScannerService.scan("Quy trình công tác. SĐT 0901234567.", PiiPolicy.MASK_BEFORE_AI))
                .thenReturn(new PiiScanResult(false, false, PiiPolicy.MASK_BEFORE_AI, PiiActionTaken.MASKED, true, false, List.of(), "Quy trình công tác. SĐT [REDACTED_PHONE]."));
        when(geminiClient.summarizeDocument(eq("Quy trình Công tác phí"), eq("Quy trình công tác. SĐT [REDACTED_PHONE].")))
                .thenReturn("- Ý chính 1: Quy trình công tác.");
        when(piiScannerService.filterLlmOutput("- Ý chính 1: Quy trình công tác."))
                .thenReturn(new OutputGuardrailResult(false, "- Ý chính 1: Quy trình công tác.", List.of()));

        DocumentAiSummaryResponse response = service.summarize(principal, docId, null);

        assertThat(response.cached()).isFalse();
        assertThat(response.summary()).isEqualTo("- Ý chính 1: Quy trình công tác.");
        assertThat(version.getAiSummary()).isEqualTo("- Ý chính 1: Quy trình công tác.");
        verify(documentVersionRepository).save(version);
        verify(jdbcTemplate).update(anyString(), eq(orgId));
        verify(auditEventService).record(eq(orgId), eq(principal.userId()), eq("AI_SUMMARIZE"), eq("DOCUMENT"), eq(docId), any());
    }

    @Test
    void summarize_shouldThrowQuotaExceededWhenMonthlyAiQuotaExhausted() {
        DocumentEntity doc = doc(true);
        DocumentVersionEntity version = version("Nội dung cần tóm tắt.", null);
        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);
        when(documentVersionRepository.findByIdAndDocumentId(versionId, docId)).thenReturn(Optional.of(version));
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), eq(orgId))).thenReturn(200);

        assertThatThrownBy(() -> service.summarize(principal, docId, null))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(apiEx.getErrorCode()).isEqualTo("QUOTA_EXCEEDED");
                });

        verify(geminiClient, never()).summarizeDocument(anyString(), anyString());
    }

    private DocumentEntity doc(boolean aiIndexable) {
        DocumentEntity doc = new DocumentEntity();
        doc.setId(docId);
        doc.setOrgId(orgId);
        doc.setCurrentVersionId(versionId);
        doc.setTitle("Quy trình Công tác phí");
        doc.setStatus(DocumentStatus.VERIFIED);
        doc.setSecurityLevel(SecurityLevel.PUBLIC_ORG);
        doc.setAiIndexable(aiIndexable);
        return doc;
    }

    private DocumentVersionEntity version(String markdown, String cachedSummary) {
        DocumentVersionEntity v = new DocumentVersionEntity();
        v.setId(versionId);
        v.setDocumentId(docId);
        v.setVersionNumber(1);
        v.setVersionLabel("v1.0");
        v.setVersionStatus(VersionStatus.CURRENT);
        v.setContentMarkdown(markdown);
        v.setAiSummary(cachedSummary);
        return v;
    }
}
