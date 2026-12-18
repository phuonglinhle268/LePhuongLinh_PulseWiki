package com.pulsewiki.idp.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.document.model.enums.IndexStatus;
import com.pulsewiki.idp.dto.request.IdpCommitRequest;
import com.pulsewiki.idp.dto.response.IdpCommitResponse;
import com.pulsewiki.idp.dto.response.RetryIndexResponse;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * Điều phối quy trình {@code POST /api/v1/idp/commit} và {@code POST /api/v1/documents/{id}/retry-index} (KAN-31).
 *
 * <p>Cố ý KHÔNG đánh dấu {@code @Transactional} ở lớp điều phối này để tách hẳn {@code TX1} (lưu trạng thái PENDING),
 * gọi HTTP AI bên ngoài transaction, và {@code TX2} (cập nhật {@code INDEXED / FAILED}).
 */
@Service
public class IdpCommitService {

    private final IdpPersistenceTxService persistenceTxService;
    private final DocumentIndexingService documentIndexingService;
    private final AuditEventService auditEventService;

    public IdpCommitService(
            IdpPersistenceTxService persistenceTxService,
            DocumentIndexingService documentIndexingService,
            AuditEventService auditEventService
    ) {
        this.persistenceTxService = persistenceTxService;
        this.documentIndexingService = documentIndexingService;
        this.auditEventService = auditEventService;
    }

    /**
     * Xác nhận lưu tài liệu từ Smart Upload (tạo mới hoặc cập nhật phiên bản) và chạy lập chỉ mục AI.
     */
    public IdpCommitResponse commit(UserPrincipal principal, IdpCommitRequest request) {
        // TX1: Commit tài liệu & phiên bản với index_status = PENDING/SKIPPED
        IdpPersistenceTxService.Tx1CommitResult tx1 = persistenceTxService.tx1CommitDocumentAndPending(principal, request);

        if (!tx1.shouldIndex()) {
            String skipMessage = tx1.aiIndexable()
                    ? "Đã lưu bản nháp tài liệu thành công (chưa xuất bản nên chưa lập chỉ mục AI)."
                    : "Đã lưu tài liệu thành công (chế độ bảo mật tắt lập chỉ mục AI).";
            return new IdpCommitResponse(
                    tx1.documentId(),
                    tx1.versionId(),
                    tx1.versionNumber(),
                    tx1.versionLabel(),
                    tx1.documentStatus(),
                    tx1.versionStatus(),
                    IndexStatus.SKIPPED,
                    0,
                    tx1.aiIndexable(),
                    tx1.lockVersion(),
                    tx1.piiFlags(),
                    skipMessage
            );
        }

        // Outside TX + TX2: Chunking -> Gemini Embedding -> Lưu document_chunks (INDEXED hoặc FAILED)
        DocumentIndexingService.IndexingOutcome outcome = documentIndexingService.indexOutsideTx(
                tx1.documentId(),
                tx1.versionId(),
                tx1.contentMarkdown()
        );

        return new IdpCommitResponse(
                tx1.documentId(),
                tx1.versionId(),
                tx1.versionNumber(),
                tx1.versionLabel(),
                tx1.documentStatus(),
                tx1.versionStatus(),
                outcome.indexStatus(),
                outcome.indexedChunks(),
                tx1.aiIndexable(),
                tx1.lockVersion(),
                tx1.piiFlags(),
                outcome.message()
        );
    }

    /**
     * Chạy lại pipeline lập chỉ mục AI cho tài liệu đang ở trạng thái {@code FAILED} hoặc {@code PENDING}.
     */
    public RetryIndexResponse retryIndex(UserPrincipal principal, UUID documentId) {
        IdpPersistenceTxService.Tx1RetryResult tx1 = persistenceTxService.tx1PrepareRetryIndex(principal, documentId);

        DocumentIndexingService.IndexingOutcome outcome = documentIndexingService.indexOutsideTx(
                tx1.documentId(),
                tx1.versionId(),
                tx1.contentMarkdown()
        );

        auditEventService.record(
                tx1.orgId(),
                principal.userId(),
                "DOC_RETRY_INDEX",
                "DOCUMENT",
                tx1.documentId(),
                Map.of(
                        "versionId", tx1.versionId().toString(),
                        "indexStatus", outcome.indexStatus().name(),
                        "indexedChunks", outcome.indexedChunks()
                )
        );

        return new RetryIndexResponse(
                tx1.documentId(),
                tx1.versionId(),
                outcome.indexStatus(),
                outcome.indexedChunks(),
                outcome.message()
        );
    }
}
