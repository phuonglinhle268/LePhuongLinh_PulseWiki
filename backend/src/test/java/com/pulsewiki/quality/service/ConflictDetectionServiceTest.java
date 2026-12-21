package com.pulsewiki.quality.service;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.document.service.DocumentAccessService;
import com.pulsewiki.idp.service.GeminiClient;
import com.pulsewiki.quality.dto.request.CheckImpactRequest;
import com.pulsewiki.quality.dto.response.CheckImpactResponse;
import com.pulsewiki.quality.model.entity.ChangeProposalEntity;
import com.pulsewiki.quality.model.enums.ProposalStatus;
import com.pulsewiki.quality.model.enums.ProposalType;
import com.pulsewiki.quality.repository.ChangeProposalRepository;
import com.pulsewiki.rag.dto.response.HybridSearchCandidate;
import com.pulsewiki.rag.repository.HybridSearchRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test cho {@link ConflictDetectionService} (KAN-42, UC-16):
 * - Chặn {@code VIEWER} và {@code SYSTEM_ADMIN} ({@code 403 AUTH_FORBIDDEN}).
 * - Chặn tài liệu nguồn có {@code ai_indexable = false}.
 * - Chạy Pre-LLM PII scan trước khi gọi Gemini.
 * - Phát hiện mâu thuẫn → tạo {@code ChangeProposal (PENDING)}, chuyển trạng thái tài liệu sang {@code CONFLICT},
 *   gửi thông báo tới {@code Doc Owner}, và cập nhật thay vì tạo trùng nếu đã có Proposal {@code PENDING}.
 */
@ExtendWith(MockitoExtension.class)
class ConflictDetectionServiceTest {

    @Mock
    private DocumentAccessService documentAccessService;
    @Mock
    private HybridSearchRepository hybridSearchRepository;
    @Mock
    private ChangeProposalRepository changeProposalRepository;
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

    private ConflictDetectionService service;
    private UserPrincipal editorPrincipal;
    private UUID orgId;

    @BeforeEach
    void setUp() {
        service = new ConflictDetectionService(
                documentAccessService,
                hybridSearchRepository,
                changeProposalRepository,
                geminiClient,
                piiScannerService,
                orgQuotaService,
                auditEventService,
                jdbcTemplate,
                new ObjectMapper()
        );
        orgId = UUID.randomUUID();
        editorPrincipal = new UserPrincipal(
                UUID.randomUUID(), orgId, "editor@alpha.vn", "Editor", Role.EDITOR, 1, Set.of(UUID.randomUUID())
        );

        lenient().when(orgQuotaService.getQuotaLimits(orgId))
                .thenReturn(new OrgQuotaLimits("PRO", 50, 10, 500, 500, 200));
        lenient().when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), eq(orgId)))
                .thenReturn(5);
        lenient().when(jdbcTemplate.queryForObject(anyString(), eq(String.class), eq(orgId)))
                .thenReturn("MASK_BEFORE_AI");
        lenient().when(piiScannerService.scanAndEnforce(anyString(), any()))
                .thenAnswer(inv -> new PiiScanResult(false, false, PiiPolicy.MASK_BEFORE_AI, PiiActionTaken.NONE, true, false, List.of(), inv.getArgument(0)));
        lenient().when(piiScannerService.scan(anyString(), eq(PiiPolicy.MASK_BEFORE_AI)))
                .thenAnswer(inv -> new PiiScanResult(false, false, PiiPolicy.MASK_BEFORE_AI, PiiActionTaken.NONE, true, false, List.of(), inv.getArgument(0)));
        lenient().when(piiScannerService.filterLlmOutput(anyString()))
                .thenAnswer(inv -> new OutputGuardrailResult(false, inv.getArgument(0), List.of()));
    }

    @Test
    void checkImpact_shouldRejectViewerAndSystemAdmin() {
        UserPrincipal viewer = new UserPrincipal(UUID.randomUUID(), orgId, "v@alpha.vn", "V", Role.VIEWER, 1, Set.of());
        UserPrincipal sysAdmin = new UserPrincipal(UUID.randomUUID(), null, "s@p.vn", "S", Role.SYSTEM_ADMIN, 1, Set.of());

        assertThatThrownBy(() -> service.checkImpact(viewer, new CheckImpactRequest(null, "Thông báo mới", "Nội dung mới")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> service.checkImpact(sysAdmin, new CheckImpactRequest(null, "Thông báo mới", "Nội dung mới")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(geminiClient, changeProposalRepository);
    }

    @Test
    void checkImpact_shouldRejectNonAiIndexableSourceDocument() {
        UUID sourceDocId = UUID.randomUUID();
        DocumentEntity sourceDoc = new DocumentEntity();
        sourceDoc.setId(sourceDocId);
        sourceDoc.setOrgId(orgId);
        sourceDoc.setAiIndexable(false);

        when(documentAccessService.loadActiveDocumentInOrg(sourceDocId, orgId)).thenReturn(sourceDoc);

        assertThatThrownBy(() -> service.checkImpact(editorPrincipal, new CheckImpactRequest(sourceDocId, null, null)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void checkImpact_shouldCreateProposalMarkConflictAndNotifyOwner() {
        UUID targetDocId = UUID.randomUUID();
        UUID targetVersionId = UUID.randomUUID();
        UUID targetOwnerId = UUID.randomUUID();

        HybridSearchCandidate candidate = new HybridSearchCandidate(
                UUID.randomUUID(), targetDocId, targetVersionId, 0, 1, "Mục 1",
                "Hạn mức khách sạn tối đa 1.200.000 VNĐ/đêm.", "Quy trình Công tác phí",
                DocType.SOP, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG, "v1.0", 0.9, 1
        );
        when(hybridSearchRepository.searchFullText(any(), anyString(), any(), anyInt()))
                .thenReturn(List.of(candidate));

        String aiJson = """
                [
                  {
                    "documentId": "%s",
                    "hasConflict": true,
                    "proposalType": "CONFLICT",
                    "reason": "Biên bản mới nâng hạn mức lưu trú lên 1.800.000 VNĐ, mâu thuẫn với mức cũ 1.200.000 VNĐ.",
                    "diffBefore": "Hạn mức khách sạn tối đa 1.200.000 VNĐ/đêm.",
                    "diffAfter": "Hạn mức khách sạn tối đa 1.800.000 VNĐ/đêm."
                  }
                ]
                """.formatted(targetDocId);
        when(geminiClient.detectDocumentConflicts(anyString(), anyString(), anyList())).thenReturn(aiJson);
        when(changeProposalRepository.findTopByDocumentIdAndSourceDocumentIdAndStatusOrderByCreatedAtDesc(
                targetDocId, null, ProposalStatus.PENDING
        )).thenReturn(Optional.empty());
        when(changeProposalRepository.save(any(ChangeProposalEntity.class))).thenAnswer(inv -> {
            ChangeProposalEntity e = inv.getArgument(0);
            if (e.getId() == null) e.setId(UUID.randomUUID());
            return e;
        });
        when(jdbcTemplate.queryForObject(
                eq("SELECT owner_id FROM documents WHERE id = ? AND org_id = ?"),
                eq(UUID.class),
                eq(targetDocId),
                eq(orgId)
        )).thenReturn(targetOwnerId);

        CheckImpactResponse response = service.checkImpact(
                editorPrincipal,
                new CheckImpactRequest(null, "Thông báo công tác phí 2027", "Từ 01/2027 hạn mức khách sạn là 1.800.000 VNĐ/đêm.")
        );

        assertThat(response.scannedDocumentsCount()).isEqualTo(1);
        assertThat(response.proposals()).hasSize(1);
        assertThat(response.proposals().get(0).documentId()).isEqualTo(targetDocId);
        assertThat(response.proposals().get(0).proposalType()).isEqualTo(ProposalType.CONFLICT);

        verify(jdbcTemplate).update("UPDATE documents SET status = 'CONFLICT', updated_at = NOW() WHERE id = ? AND org_id = ?", targetDocId, orgId);
        verify(jdbcTemplate).update(
                eq("INSERT INTO notifications (org_id, recipient_id, type, title, target_id) VALUES (?, ?, 'CONFLICT_DETECTED', ?, ?)"),
                eq(orgId), eq(targetOwnerId), anyString(), any(UUID.class)
        );
        verify(auditEventService).record(eq(orgId), eq(editorPrincipal.userId()), eq("AI_CHECK_IMPACT"), eq("ORGANIZATION"), eq(orgId), any());
    }

    @Test
    void checkImpact_shouldUpdateExistingPendingProposalInsteadOfDuplicating() {
        UUID sourceDocId = UUID.randomUUID();
        UUID targetDocId = UUID.randomUUID();
        UUID targetVersionId = UUID.randomUUID();

        DocumentEntity sourceDoc = new DocumentEntity();
        sourceDoc.setId(sourceDocId);
        sourceDoc.setOrgId(orgId);
        sourceDoc.setTitle("Quyết định mới");
        sourceDoc.setCurrentVersionId(UUID.randomUUID());
        sourceDoc.setAiIndexable(true);
        when(documentAccessService.loadActiveDocumentInOrg(sourceDocId, orgId)).thenReturn(sourceDoc);
        when(jdbcTemplate.queryForObject(
                eq("SELECT content_markdown FROM document_versions WHERE id = ? AND document_id = ?"),
                eq(String.class),
                eq(sourceDoc.getCurrentVersionId()),
                eq(sourceDocId)
        )).thenReturn("Quy định mới thay thế mức cũ.");

        HybridSearchCandidate candidate = new HybridSearchCandidate(
                UUID.randomUUID(), targetDocId, targetVersionId, 0, 1, "Mục 1",
                "Nội dung cũ", "Tài liệu đích",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG, "v1.0", 0.9, 1
        );
        when(hybridSearchRepository.searchFullText(any(), anyString(), any(), anyInt())).thenReturn(List.of(candidate));
        when(geminiClient.detectDocumentConflicts(anyString(), anyString(), anyList())).thenReturn("""
                [{"documentId":"%s","hasConflict":true,"proposalType":"OUTDATED","reason":"Thông tin cũ","diffBefore":"Cũ","diffAfter":"Mới"}]
                """.formatted(targetDocId));

        ChangeProposalEntity existing = new ChangeProposalEntity();
        existing.setId(UUID.randomUUID());
        existing.setOrgId(orgId);
        existing.setDocumentId(targetDocId);
        existing.setSourceDocumentId(sourceDocId);
        existing.setStatus(ProposalStatus.PENDING);

        when(changeProposalRepository.findTopByDocumentIdAndSourceDocumentIdAndStatusOrderByCreatedAtDesc(
                targetDocId, sourceDocId, ProposalStatus.PENDING
        )).thenReturn(Optional.of(existing));
        when(changeProposalRepository.save(any(ChangeProposalEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        CheckImpactResponse response = service.checkImpact(editorPrincipal, new CheckImpactRequest(sourceDocId, null, null));

        assertThat(response.proposals()).hasSize(1);
        assertThat(response.proposals().get(0).proposalId()).isEqualTo(existing.getId());
        assertThat(response.proposals().get(0).updatedExisting()).isTrue();

        ArgumentCaptor<ChangeProposalEntity> captor = ArgumentCaptor.forClass(ChangeProposalEntity.class);
        verify(changeProposalRepository).save(captor.capture());
        assertThat(captor.getValue().getProposalType()).isEqualTo(ProposalType.OUTDATED);
        assertThat(captor.getValue().getDiffAfter()).isEqualTo("Mới");
    }
}
