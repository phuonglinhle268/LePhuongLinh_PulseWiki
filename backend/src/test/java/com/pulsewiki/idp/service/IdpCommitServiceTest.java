package com.pulsewiki.idp.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.IndexStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.document.model.enums.VersionStatus;
import com.pulsewiki.idp.dto.request.IdpCommitAction;
import com.pulsewiki.idp.dto.request.IdpCommitRequest;
import com.pulsewiki.idp.dto.response.IdpCommitResponse;
import com.pulsewiki.idp.dto.response.RetryIndexResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiểm thử đơn vị cho quy trình tách transaction TX1/TX2 của {@link IdpCommitService} và {@link DocumentIndexingService}.
 */
@ExtendWith(MockitoExtension.class)
class IdpCommitServiceTest {

    @Mock
    private IdpPersistenceTxService persistenceTxService;

    @Mock
    private GeminiClient geminiClient;

    @Mock
    private AuditEventService auditEventService;

    private IdpCommitService idpCommitService;

    private final UUID orgId = UUID.fromString("22222222-2222-2222-2222-222222222201");
    private final UUID userId = UUID.fromString("55555555-5555-5555-5555-555555555502");
    private final UUID deptId = UUID.fromString("44444444-4444-4444-4444-444444444401");
    private final UserPrincipal ownerPrincipal = new UserPrincipal(
            userId, orgId, "owner.hr@alpha.vn", "Trần Lan Anh", Role.DOC_OWNER, 1, Set.of(deptId)
    );

    @BeforeEach
    void setUp() {
        PiiScannerService piiScannerService = new PiiScannerService();
        ChunkingService chunkingService = new ChunkingService();
        DocumentIndexingService indexingService = new DocumentIndexingService(
                piiScannerService,
                chunkingService,
                geminiClient,
                persistenceTxService
        );
        idpCommitService = new IdpCommitService(persistenceTxService, indexingService, auditEventService);
    }

    @Test
    void commit_shouldExecuteTx1ThenMaskPiiThenEmbedOutsideTxThenTx2Indexed() {
        UUID docId = UUID.randomUUID();
        UUID verId = UUID.randomUUID();
        String rawMarkdown = "# Chính sách mới\nLiên hệ 0912345678 để hỗ trợ hoàn ứng.";

        IdpCommitRequest request = new IdpCommitRequest(
                orgId + "/abc.md",
                IdpCommitAction.CREATE_NEW,
                null,
                null,
                deptId,
                "Chính sách mới",
                DocType.POLICY,
                SecurityLevel.PUBLIC_ORG,
                true,
                rawMarkdown,
                "Tóm tắt",
                List.of("hr"),
                null,
                null,
                90,
                null,
                true
        );

        when(persistenceTxService.tx1CommitDocumentAndPending(ownerPrincipal, request))
                .thenReturn(new IdpPersistenceTxService.Tx1CommitResult(
                        orgId, docId, verId, 1, "v1.0",
                        DocumentStatus.VERIFIED, VersionStatus.CURRENT, IndexStatus.PENDING,
                        true, 0, List.of(), true, rawMarkdown
                ));

        float[] vector768 = new float[768];
        vector768[0] = 0.5f;
        when(geminiClient.embedBatch(anyList()))
                .thenReturn(List.of(vector768));
        when(persistenceTxService.tx2CompleteIndexing(eq(docId), eq(verId), anyList(), anyList()))
                .thenReturn(1);

        IdpCommitResponse response = idpCommitService.commit(ownerPrincipal, request);

        assertThat(response.indexStatus()).isEqualTo(IndexStatus.INDEXED);
        assertThat(response.indexedChunks()).isEqualTo(1);

        // Đảm bảo text gửi sang Gemini Embedding đã được che mờ số điện thoại
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> textsCaptor = ArgumentCaptor.forClass(List.class);
        verify(geminiClient).embedBatch(textsCaptor.capture());
        assertThat(textsCaptor.getValue().get(0)).doesNotContain("0912345678");
        assertThat(textsCaptor.getValue().get(0)).contains("[REDACTED_PHONE]");
    }

    @Test
    void commit_shouldMarkFailedInTx2WhenGeminiThrows503_withoutRollingBackTx1() {
        UUID docId = UUID.randomUUID();
        UUID verId = UUID.randomUUID();
        String rawMarkdown = "# Quy trình chuẩn\nNội dung hợp lệ.";

        IdpCommitRequest request = new IdpCommitRequest(
                orgId + "/abc.md",
                IdpCommitAction.CREATE_NEW,
                null,
                null,
                deptId,
                "Quy trình chuẩn",
                DocType.SOP,
                SecurityLevel.DEPARTMENT,
                true,
                rawMarkdown,
                null,
                List.of(),
                null,
                null,
                90,
                null,
                true
        );

        when(persistenceTxService.tx1CommitDocumentAndPending(ownerPrincipal, request))
                .thenReturn(new IdpPersistenceTxService.Tx1CommitResult(
                        orgId, docId, verId, 1, "v1.0",
                        DocumentStatus.VERIFIED, VersionStatus.CURRENT, IndexStatus.PENDING,
                        true, 0, List.of(), true, rawMarkdown
                ));
        when(geminiClient.embedBatch(anyList()))
                .thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE", "Quota exceeded"));

        IdpCommitResponse response = idpCommitService.commit(ownerPrincipal, request);

        assertThat(response.documentId()).isEqualTo(docId);
        assertThat(response.indexStatus()).isEqualTo(IndexStatus.FAILED);
        assertThat(response.indexedChunks()).isZero();
        verify(persistenceTxService).tx2MarkIndexFailed(docId, verId);
        verify(persistenceTxService, never()).tx2CompleteIndexing(any(), any(), anyList(), anyList());
    }

    @Test
    void commit_shouldSkipIndexingWhenDraftOrAiIndexableFalse() {
        UUID docId = UUID.randomUUID();
        UUID verId = UUID.randomUUID();

        IdpCommitRequest request = new IdpCommitRequest(
                orgId + "/abc.md",
                IdpCommitAction.CREATE_NEW,
                null,
                null,
                deptId,
                "Bản nháp",
                DocType.SOP,
                SecurityLevel.DEPARTMENT,
                true,
                "Nội dung nháp",
                null,
                List.of(),
                null,
                null,
                90,
                null,
                false
        );

        when(persistenceTxService.tx1CommitDocumentAndPending(ownerPrincipal, request))
                .thenReturn(new IdpPersistenceTxService.Tx1CommitResult(
                        orgId, docId, verId, 1, "v1.0",
                        DocumentStatus.DRAFT, VersionStatus.DRAFT, IndexStatus.SKIPPED,
                        true, 0, List.of(), false, "Nội dung nháp"
                ));

        IdpCommitResponse response = idpCommitService.commit(ownerPrincipal, request);

        assertThat(response.indexStatus()).isEqualTo(IndexStatus.SKIPPED);
        assertThat(response.indexedChunks()).isZero();
        verify(geminiClient, never()).embedBatch(anyList());
    }

    @Test
    void retryIndex_shouldRunOutsideTxAndRecordAuditLog() {
        UUID docId = UUID.randomUUID();
        UUID verId = UUID.randomUUID();

        when(persistenceTxService.tx1PrepareRetryIndex(ownerPrincipal, docId))
                .thenReturn(new IdpPersistenceTxService.Tx1RetryResult(orgId, docId, verId, "# Retry\nNội dung mới."));

        float[] vec = new float[768];
        vec[0] = 0.25f;
        when(geminiClient.embedBatch(anyList())).thenReturn(List.of(vec));
        when(persistenceTxService.tx2CompleteIndexing(eq(docId), eq(verId), anyList(), anyList())).thenReturn(1);

        RetryIndexResponse response = idpCommitService.retryIndex(ownerPrincipal, docId);

        assertThat(response.indexStatus()).isEqualTo(IndexStatus.INDEXED);
        assertThat(response.indexedChunks()).isEqualTo(1);
        verify(auditEventService).record(
                eq(orgId),
                eq(userId),
                eq("DOC_RETRY_INDEX"),
                eq("DOCUMENT"),
                eq(docId),
                any()
        );
    }
}
