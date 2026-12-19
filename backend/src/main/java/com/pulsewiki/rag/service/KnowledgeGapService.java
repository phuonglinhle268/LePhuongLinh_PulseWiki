package com.pulsewiki.rag.service;

import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.rag.dto.request.RagPermissionContext;
import com.pulsewiki.rag.repository.KnowledgeGapRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Dịch vụ ghi nhận & gom nhóm {@code Knowledge Gap} bằng {@code pgvector} (ngưỡng cosine {@code >= 0.85})
 * khi câu hỏi RAG không có đoạn trích nào đạt ngưỡng tin cậy Rerank (KAN-37, UC-13).
 */
@Service
public class KnowledgeGapService {

    public static final double DEFAULT_SIMILARITY_THRESHOLD = 0.85d;

    private final KnowledgeGapRepository knowledgeGapRepository;
    private final PiiScannerService piiScannerService;

    public KnowledgeGapService(
            KnowledgeGapRepository knowledgeGapRepository,
            PiiScannerService piiScannerService
    ) {
        this.knowledgeGapRepository = knowledgeGapRepository;
        this.piiScannerService = piiScannerService;
    }

    /**
     * So sánh vector câu hỏi với các Gap đang {@code OPEN} trong tổ chức:
     * nếu tương đồng {@code >= 0.85} thì tăng {@code frequency}, ngược lại tạo Gap mới sau khi lọc sạch PII.
     */
    @Transactional
    public UUID recordOrMergeGap(
            RagPermissionContext context,
            UUID requestedDepartmentId,
            String question,
            float[] questionEmbedding
    ) {
        context.requireCompanyContext();
        String sanitizedQuestion = piiScannerService.filterLlmOutput(question == null ? "" : question.trim())
                .safeOutput();

        if (questionEmbedding != null && questionEmbedding.length > 0) {
            var existingGapId = knowledgeGapRepository.findMostSimilarOpenGap(
                    context.orgId(),
                    questionEmbedding,
                    DEFAULT_SIMILARITY_THRESHOLD
            );
            if (existingGapId.isPresent()) {
                knowledgeGapRepository.incrementFrequency(existingGapId.get());
                return existingGapId.get();
            }
        }

        UUID effectiveDeptId = requestedDepartmentId != null
                ? requestedDepartmentId
                : context.departmentIds().stream().findFirst().orElse(null);

        return knowledgeGapRepository.insertOpenGap(
                context.orgId(),
                effectiveDeptId,
                sanitizedQuestion,
                questionEmbedding,
                context.userId()
        );
    }
}
