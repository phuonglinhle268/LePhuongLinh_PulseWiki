package com.pulsewiki.quality.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.response.DocumentVersionResponse;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.VersionStatus;
import com.pulsewiki.document.repository.DocumentRepository;
import com.pulsewiki.document.repository.DocumentVersionRepository;
import com.pulsewiki.document.service.DocumentAccessService;
import com.pulsewiki.document.service.DocumentVersionService;
import com.pulsewiki.idp.service.DocumentIndexingService;
import com.pulsewiki.quality.dto.request.ApproveProposalRequest;
import com.pulsewiki.quality.dto.request.BatchApproveProposalsRequest;
import com.pulsewiki.quality.dto.request.RejectProposalRequest;
import com.pulsewiki.quality.dto.response.BatchApproveResponse;
import com.pulsewiki.quality.dto.response.ChangeProposalResponse;
import com.pulsewiki.quality.model.entity.ChangeProposalEntity;
import com.pulsewiki.quality.model.enums.ProposalStatus;
import com.pulsewiki.quality.model.enums.ProposalType;
import com.pulsewiki.quality.repository.ChangeProposalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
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
import static org.mockito.Mockito.when;

/**
 * Unit test cho {@link ChangeProposalService} (KAN-43, UC-17, AT-06):
 * - Duyệt Proposal tạo phiên bản mới, đóng Proposal ({@code APPROVED}), đánh dấu các Proposal khác {@code STALE} và re-index.
 * - Chặn duyệt Proposal nền cũ ({@code baseVersionId != currentVersionId}) → {@code 409 PROPOSAL_STALE}.
 * - Từ chối Proposal ({@code REJECTED}) và khôi phục trạng thái tài liệu về {@code VERIFIED}.
 * - Tái đối chiếu ({@code recheck}) chuyển Proposal {@code STALE -> PENDING} trên {@code currentVersionId} mới.
 */
@ExtendWith(MockitoExtension.class)
class ChangeProposalServiceTest {

    @Mock
    private ChangeProposalRepository changeProposalRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private DocumentVersionRepository documentVersionRepository;
    @Mock
    private DocumentAccessService documentAccessService;
    @Mock
    private DocumentVersionService documentVersionService;
    @Mock
    private DocumentIndexingService documentIndexingService;
    @Mock
    private ProposalStateTxService proposalStateTxService;
    @Mock
    private AuditEventService auditEventService;

    private ChangeProposalService service;
    private UserPrincipal ownerPrincipal;
    private UUID orgId;
    private UUID docId;
    private UUID baseVersionId;

    @BeforeEach
    void setUp() {
        service = new ChangeProposalService(
                changeProposalRepository,
                documentRepository,
                documentVersionRepository,
                documentAccessService,
                documentVersionService,
                documentIndexingService,
                proposalStateTxService,
                auditEventService
        );
        orgId = UUID.randomUUID();
        docId = UUID.randomUUID();
        baseVersionId = UUID.randomUUID();
        ownerPrincipal = new UserPrincipal(
                UUID.randomUUID(), orgId, "owner.hr@alpha.vn", "Owner HR", Role.DOC_OWNER, 1, Set.of()
        );
        lenient().when(documentAccessService.requireCompanyOrgId(ownerPrincipal)).thenReturn(orgId);
        lenient().when(changeProposalRepository.save(any(ChangeProposalEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void approve_shouldCreateNewVersionMarkSiblingPendingStaleAndReindex() {
        UUID proposalId = UUID.randomUUID();
        UUID siblingId = UUID.randomUUID();
        UUID newVersionId = UUID.randomUUID();

        DocumentEntity doc = doc(baseVersionId, DocumentStatus.CONFLICT, true);
        ChangeProposalEntity proposal = proposal(proposalId, baseVersionId, ProposalStatus.PENDING);
        ChangeProposalEntity sibling = proposal(siblingId, baseVersionId, ProposalStatus.PENDING);

        when(changeProposalRepository.findByIdAndOrgId(proposalId, orgId)).thenReturn(Optional.of(proposal));
        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);
        when(documentVersionService.createNewVersion(eq(ownerPrincipal), eq(docId), any()))
                .thenReturn(new DocumentVersionResponse(
                        newVersionId, docId, 2, "v2.0", VersionStatus.CURRENT,
                        "Nội dung mới", "hash", null, "note", List.of(), ownerPrincipal.userId(), Instant.now()
                ));
        when(changeProposalRepository.findByDocumentIdAndStatus(docId, ProposalStatus.PENDING))
                .thenReturn(List.of(sibling));

        ChangeProposalResponse response = service.approve(
                ownerPrincipal,
                proposalId,
                new ApproveProposalRequest(0, "Nội dung mới đã chỉnh sửa", "Đồng ý cập nhật")
        );

        assertThat(response.status()).isEqualTo(ProposalStatus.APPROVED);
        assertThat(sibling.getStatus()).isEqualTo(ProposalStatus.STALE);
        verify(documentIndexingService).indexOutsideTx(docId, newVersionId, "Nội dung mới đã chỉnh sửa");
        verify(auditEventService).record(eq(orgId), eq(ownerPrincipal.userId()), eq("APPROVE_PROPOSAL"), eq("CHANGE_PROPOSAL"), eq(proposalId), any());
    }

    @Test
    void approve_shouldMarkStaleAndThrow409WhenBaseVersionDiffersFromCurrentVersion() {
        UUID proposalId = UUID.randomUUID();
        UUID newerVersionId = UUID.randomUUID();

        DocumentEntity doc = doc(newerVersionId, DocumentStatus.VERIFIED, true);
        ChangeProposalEntity proposal = proposal(proposalId, baseVersionId, ProposalStatus.PENDING);

        when(changeProposalRepository.findByIdAndOrgId(proposalId, orgId)).thenReturn(Optional.of(proposal));
        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);

        assertThatThrownBy(() -> service.approve(ownerPrincipal, proposalId, new ApproveProposalRequest(0, null, null)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getErrorCode()).isEqualTo("PROPOSAL_STALE");
                });

        verify(proposalStateTxService).markStale(proposalId);
        verify(documentVersionService, never()).createNewVersion(any(), any(), any());
        verify(documentIndexingService, never()).indexOutsideTx(any(), any(), anyString());
    }

    @Test
    void reject_shouldCloseProposalAndRestoreVerifiedWhenNoPendingRemains() {
        UUID proposalId = UUID.randomUUID();
        DocumentEntity doc = doc(baseVersionId, DocumentStatus.CONFLICT, true);
        ChangeProposalEntity proposal = proposal(proposalId, baseVersionId, ProposalStatus.PENDING);

        when(changeProposalRepository.findByIdAndOrgId(proposalId, orgId)).thenReturn(Optional.of(proposal));
        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);
        when(changeProposalRepository.countByDocumentIdAndStatus(docId, ProposalStatus.PENDING)).thenReturn(0L);

        ChangeProposalResponse response = service.reject(
                ownerPrincipal,
                proposalId,
                new RejectProposalRequest("Thông tin đề xuất chưa chính xác theo quyết định mới", 0)
        );

        assertThat(response.status()).isEqualTo(ProposalStatus.REJECTED);
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.VERIFIED);
        verify(documentRepository).save(doc);
        verify(auditEventService).record(eq(orgId), eq(ownerPrincipal.userId()), eq("REJECT_PROPOSAL"), eq("CHANGE_PROPOSAL"), eq(proposalId), any());
    }

    @Test
    void recheck_shouldRebaseStaleProposalOntoCurrentVersion() {
        UUID proposalId = UUID.randomUUID();
        UUID newerVersionId = UUID.randomUUID();
        DocumentEntity doc = doc(newerVersionId, DocumentStatus.VERIFIED, true);
        ChangeProposalEntity proposal = proposal(proposalId, baseVersionId, ProposalStatus.STALE);

        when(changeProposalRepository.findByIdAndOrgId(proposalId, orgId)).thenReturn(Optional.of(proposal));
        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc);

        ChangeProposalResponse response = service.recheck(ownerPrincipal, proposalId);

        assertThat(response.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(response.baseVersionId()).isEqualTo(newerVersionId);
    }

    @Test
    void batchApprove_shouldApproveValidAndReportStaleConflicts() {
        UUID p1Id = UUID.randomUUID();
        UUID p2Id = UUID.randomUUID();
        UUID newVersionId = UUID.randomUUID();

        DocumentEntity doc1 = doc(baseVersionId, DocumentStatus.CONFLICT, true);
        ChangeProposalEntity p1 = proposal(p1Id, baseVersionId, ProposalStatus.PENDING);

        UUID doc2Id = UUID.randomUUID();
        DocumentEntity doc2 = new DocumentEntity();
        doc2.setId(doc2Id);
        doc2.setOrgId(orgId);
        doc2.setCurrentVersionId(UUID.randomUUID());
        doc2.setStatus(DocumentStatus.VERIFIED);
        ChangeProposalEntity p2 = proposal(p2Id, baseVersionId, ProposalStatus.PENDING);
        p2.setDocumentId(doc2Id);

        when(changeProposalRepository.findByIdAndOrgId(p1Id, orgId)).thenReturn(Optional.of(p1));
        when(changeProposalRepository.findByIdAndOrgId(p2Id, orgId)).thenReturn(Optional.of(p2));
        when(documentAccessService.loadActiveDocumentInOrg(docId, orgId)).thenReturn(doc1);
        when(documentAccessService.loadActiveDocumentInOrg(doc2Id, orgId)).thenReturn(doc2);
        when(documentVersionService.createNewVersion(eq(ownerPrincipal), eq(docId), any()))
                .thenReturn(new DocumentVersionResponse(
                        newVersionId, docId, 2, "v2.0", VersionStatus.CURRENT,
                        "Mới", "hash", null, "note", List.of(), ownerPrincipal.userId(), Instant.now()
                ));
        when(changeProposalRepository.findByDocumentIdAndStatus(docId, ProposalStatus.PENDING)).thenReturn(List.of());

        BatchApproveResponse response = service.batchApprove(
                ownerPrincipal,
                new BatchApproveProposalsRequest(List.of(p1Id, p2Id), "Duyệt hàng loạt")
        );

        assertThat(response.approvedIds()).containsExactly(p1Id);
        assertThat(response.skipped()).hasSize(1);
        assertThat(response.skipped().get(0).proposalId()).isEqualTo(p2Id);
        assertThat(response.skipped().get(0).errorCode()).isEqualTo("PROPOSAL_STALE");
    }

    private DocumentEntity doc(UUID currentVersionId, DocumentStatus status, boolean aiIndexable) {
        DocumentEntity doc = new DocumentEntity();
        doc.setId(docId);
        doc.setOrgId(orgId);
        doc.setTitle("Quy trình Công tác phí");
        doc.setCurrentVersionId(currentVersionId);
        doc.setStatus(status);
        doc.setAiIndexable(aiIndexable);
        doc.setLockVersion(0);
        return doc;
    }

    private ChangeProposalEntity proposal(UUID id, UUID baseVerId, ProposalStatus status) {
        ChangeProposalEntity p = new ChangeProposalEntity();
        p.setId(id);
        p.setOrgId(orgId);
        p.setDocumentId(docId);
        p.setBaseVersionId(baseVerId);
        p.setProposalType(ProposalType.CONFLICT);
        p.setReason("Thay đổi hạn mức");
        p.setDiffBefore("Cũ");
        p.setDiffAfter("Mới");
        p.setStatus(status);
        p.setLockVersion(0);
        return p;
    }
}
