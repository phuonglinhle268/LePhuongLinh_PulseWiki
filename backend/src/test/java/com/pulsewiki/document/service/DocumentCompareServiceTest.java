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
import com.pulsewiki.document.dto.response.DiffChangeType;
import com.pulsewiki.document.dto.response.DocumentCompareResponse;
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
 * Unit test cho {@link DocumentCompareService} (KAN-40, UC-15):
 * - Luôn trả Line-level Diff cục bộ kể cả khi {@code ai_indexable = false} hoặc hết quota/AI lỗi.
 * - Khi {@code ai_indexable = true} và còn quota: che mờ PII cục bộ trước khi gọi Gemini sinh Semantic Diff,
 *   lọc PII đầu ra, trừ quota và ghi Audit Log.
 */
@ExtendWith(MockitoExtension.class)
class DocumentCompareServiceTest {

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

    private DocumentCompareService service;
    private UserPrincipal principal;
    private UUID orgId;
    private UUID docId;
    private UUID v1Id;
    private UUID v2Id;

    @BeforeEach
    void setUp() {
        service = new DocumentCompareService(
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
        v1Id = UUID.randomUUID();
        v2Id = UUID.randomUUID();
        principal = new UserPrincipal(
                UUID.randomUUID(), orgId, "viewer@alpha.vn", "Viewer", Role.VIEWER, 1, Set.of()
        );

        lenient().when(documentAccessService.requireCompanyOrgId(principal)).thenReturn(orgId);
        lenient().when(orgQuotaService.getQuotaLimits(orgId))
                .thenReturn(new OrgQuotaLimits("PRO", 50, 10, 500, 500, 200));
        lenient().when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), eq(orgId)))
                .thenReturn(5);
        lenient().when(piiScannerService.scan(anyString(), eq(PiiPolicy.MASK_BEFORE_AI)))
                .thenAnswer(inv -> new PiiScanResult(false, false, PiiPolicy.MASK_BEFORE_AI, PiiActionTaken.NONE, true, false, List.of(), inv.getArgument(0)));
        lenient().when(piiScannerService.filterLlmOutput(anyString()))
                .thenAnswer(inv -> new OutputGuardrailResult(false, inv.getArgument(0), List.of()));
    }

    @Test
    void compare_shouldReturnLineDiffAndSemanticSummaryWhenAiEnabled() {
        DocumentEntity doc = doc(true);
        DocumentVersionEntity v1 = version(v1Id, "v1.0", "Dòng 1 giữ nguyên\nHạn mức 1.200.000 VNĐ");
        DocumentVersionEntity v2 = version(v2Id, "v2.0", "Dòng 1 giữ nguyên\nHạn mức 1.500.000 VNĐ\nThêm mới 07 ngày");

        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);
        when(documentVersionRepository.findByIdAndDocumentId(v1Id, docId)).thenReturn(Optional.of(v1));
        when(documentVersionRepository.findByIdAndDocumentId(v2Id, docId)).thenReturn(Optional.of(v2));
        when(geminiClient.explainVersionDiff(eq("Quy trình Công tác phí"), eq("v1.0"), anyString(), eq("v2.0"), anyString()))
                .thenReturn("Tăng hạn mức lưu trú từ 1.200.000 lên 1.500.000 VNĐ/đêm.");

        DocumentCompareResponse response = service.compare(principal, docId, v1Id, v2Id);

        assertThat(response.addedLines()).isEqualTo(2);
        assertThat(response.removedLines()).isEqualTo(1);
        assertThat(response.lineDiffs()).anyMatch(d -> d.type() == DiffChangeType.UNCHANGED && d.content().equals("Dòng 1 giữ nguyên"));
        assertThat(response.lineDiffs()).anyMatch(d -> d.type() == DiffChangeType.REMOVED && d.content().contains("1.200.000"));
        assertThat(response.lineDiffs()).anyMatch(d -> d.type() == DiffChangeType.ADDED && d.content().contains("1.500.000"));
        assertThat(response.semanticSummary()).contains("1.500.000");
        assertThat(response.semanticDiffNote()).isNull();

        verify(jdbcTemplate).update(anyString(), eq(orgId));
        verify(auditEventService).record(eq(orgId), eq(principal.userId()), eq("AI_COMPARE"), eq("DOCUMENT"), eq(docId), any());
    }

    @Test
    void compare_shouldReturnLineDiffOnlyWhenAiIndexableIsFalse() {
        DocumentEntity doc = doc(false);
        DocumentVersionEntity v1 = version(v1Id, "v1.0", "Lương cũ: 10tr");
        DocumentVersionEntity v2 = version(v2Id, "v2.0", "Lương mới: 12tr");

        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);
        when(documentVersionRepository.findByIdAndDocumentId(v1Id, docId)).thenReturn(Optional.of(v1));
        when(documentVersionRepository.findByIdAndDocumentId(v2Id, docId)).thenReturn(Optional.of(v2));

        DocumentCompareResponse response = service.compare(principal, docId, v1Id, v2Id);

        assertThat(response.addedLines()).isEqualTo(1);
        assertThat(response.removedLines()).isEqualTo(1);
        assertThat(response.semanticSummary()).isNull();
        assertThat(response.semanticDiffNote()).contains("không cho phép");
        verifyNoInteractions(geminiClient);
    }

    @Test
    void compare_shouldDegradeGracefullyWhenAiUnavailableOrQuotaExhausted() {
        DocumentEntity doc = doc(true);
        DocumentVersionEntity v1 = version(v1Id, "v1.0", "A");
        DocumentVersionEntity v2 = version(v2Id, "v2.0", "B");

        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);
        when(documentVersionRepository.findByIdAndDocumentId(v1Id, docId)).thenReturn(Optional.of(v1));
        when(documentVersionRepository.findByIdAndDocumentId(v2Id, docId)).thenReturn(Optional.of(v2));
        when(geminiClient.explainVersionDiff(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE", "AI down"));

        DocumentCompareResponse response = service.compare(principal, docId, v1Id, v2Id);

        assertThat(response.addedLines()).isEqualTo(1);
        assertThat(response.removedLines()).isEqualTo(1);
        assertThat(response.semanticSummary()).isNull();
        assertThat(response.semanticDiffNote()).isNotBlank();
        verify(jdbcTemplate, never()).update(anyString(), eq(orgId));
    }

    @Test
    void compare_shouldThrowNotFoundWhenVersionDoesNotBelongToDocument() {
        DocumentEntity doc = doc(true);
        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);
        when(documentVersionRepository.findByIdAndDocumentId(v1Id, docId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.compare(principal, docId, v1Id, v2Id))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    private DocumentEntity doc(boolean aiIndexable) {
        DocumentEntity doc = new DocumentEntity();
        doc.setId(docId);
        doc.setOrgId(orgId);
        doc.setTitle("Quy trình Công tác phí");
        doc.setStatus(DocumentStatus.VERIFIED);
        doc.setSecurityLevel(SecurityLevel.PUBLIC_ORG);
        doc.setAiIndexable(aiIndexable);
        return doc;
    }

    private DocumentVersionEntity version(UUID id, String label, String markdown) {
        DocumentVersionEntity v = new DocumentVersionEntity();
        v.setId(id);
        v.setDocumentId(docId);
        v.setVersionLabel(label);
        v.setVersionStatus(VersionStatus.CURRENT);
        v.setContentMarkdown(markdown);
        return v;
    }
}
