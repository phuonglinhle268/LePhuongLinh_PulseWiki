package com.pulsewiki.idp.service;

import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.document.model.enums.IndexStatus;
import com.pulsewiki.idp.dto.response.DocumentChunkDraft;
import com.pulsewiki.idp.dto.response.ExtractedPage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Điều phối lập chỉ mục ngoài Database Transaction (Quy tắc bất biến #5 — BR-CONS-01):
 * 1. Che mờ PII cục bộ ({@link PiiScannerService}) để không gửi dữ liệu nhạy cảm lên API Embedding.
 * 2. Cắt đoạn ({@link ChunkingService}) kèm {@code pageNumber} và {@code sectionTitle}.
 * 3. Gọi {@link GeminiClient#embedBatch} hoàn toàn bên ngoài DB Transaction.
 * 4. Mở {@code TX2} ngắn cập nhật {@code document_chunks} và {@code index_status = INDEXED} (hoặc {@code FAILED} nếu lỗi).
 */
@Service
public class DocumentIndexingService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIndexingService.class);

    private final PiiScannerService piiScannerService;
    private final ChunkingService chunkingService;
    private final GeminiClient geminiClient;
    private final IdpPersistenceTxService persistenceTxService;

    public DocumentIndexingService(
            PiiScannerService piiScannerService,
            ChunkingService chunkingService,
            GeminiClient geminiClient,
            IdpPersistenceTxService persistenceTxService
    ) {
        this.piiScannerService = piiScannerService;
        this.chunkingService = chunkingService;
        this.geminiClient = geminiClient;
        this.persistenceTxService = persistenceTxService;
    }

    /** Kết quả sau khi hoàn tất pipeline lập chỉ mục ngoài transaction. */
    public record IndexingOutcome(
            IndexStatus indexStatus,
            int indexedChunks,
            String message
    ) {
    }

    /**
     * Thực thi lập chỉ mục ngoài transaction và chốt kết quả qua {@code TX2}.
     * Tuyệt đối KHÔNG gắn {@code @Transactional} ở đây để tránh giữ DB connection khi gọi HTTP AI.
     */
    public IndexingOutcome indexOutsideTx(UUID documentId, UUID versionId, String rawMarkdown) {
        try {
            // Luôn che mờ PII trước khi chia chunk và gửi sang Gemini Embedding
            PiiScanResult masked = piiScannerService.scanAndEnforce(
                    rawMarkdown == null ? "" : rawMarkdown,
                    PiiPolicy.MASK_BEFORE_AI
            );
            String safeText = masked.sanitizedTextForAi() != null ? masked.sanitizedTextForAi() : "";

            List<DocumentChunkDraft> chunks = chunkingService.chunkPages(List.of(new ExtractedPage(1, safeText)));
            if (chunks.isEmpty()) {
                persistenceTxService.tx2CompleteIndexing(documentId, versionId, List.of(), List.of());
                return new IndexingOutcome(
                        IndexStatus.INDEXED,
                        0,
                        "Đã lưu tài liệu thành công (không có nội dung văn bản để lập chỉ mục)."
                );
            }

            List<String> chunkContents = chunks.stream()
                    .map(DocumentChunkDraft::content)
                    .toList();
            List<float[]> embeddings = geminiClient.embedBatch(chunkContents);

            if (embeddings == null || embeddings.size() != chunks.size()) {
                persistenceTxService.tx2MarkIndexFailed(documentId, versionId);
                return new IndexingOutcome(
                        IndexStatus.FAILED,
                        0,
                        "Đã lưu tài liệu nhưng số lượng vector AI trả về không khớp. Vui lòng bấm Thử lại chỉ mục."
                );
            }

            int inserted = persistenceTxService.tx2CompleteIndexing(documentId, versionId, chunks, embeddings);
            return new IndexingOutcome(
                    IndexStatus.INDEXED,
                    inserted,
                    "Đã lưu tài liệu và lập chỉ mục Vector AI thành công (" + inserted + " đoạn)."
            );
        } catch (RuntimeException ex) {
            // Không ghi nội dung tài liệu hoặc PII vào log (Quy tắc bất biến #3)
            log.warn("Lập chỉ mục AI thất bại cho documentId={}, versionId={}: {}", documentId, versionId, ex.getMessage());
            persistenceTxService.tx2MarkIndexFailed(documentId, versionId);
            return new IndexingOutcome(
                    IndexStatus.FAILED,
                    0,
                    "Đã lưu tài liệu nhưng lập chỉ mục AI tạm thời lỗi. Bạn có thể bấm Retry Indexing để thử lại."
            );
        }
    }
}
