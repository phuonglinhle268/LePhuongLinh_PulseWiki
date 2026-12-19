package com.pulsewiki.rag.service;

import com.pulsewiki.audit.dto.response.OutputGuardrailResult;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.rag.dto.request.RagPermissionContext;
import com.pulsewiki.rag.repository.KnowledgeGapRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test cho {@link KnowledgeGapService} (KAN-37, UC-13):
 * - Gom nhóm khi có Gap đang {@code OPEN} có độ tương đồng {@code >= 0.85} (tăng {@code frequency}).
 * - Tạo mới Gap khi chưa có Gap tương đồng, ưu tiên {@code requestedDepartmentId} hoặc phòng ban của user.
 * - Làm sạch PII trong câu hỏi trước khi lưu.
 */
@ExtendWith(MockitoExtension.class)
class KnowledgeGapServiceTest {

    @Mock
    private KnowledgeGapRepository knowledgeGapRepository;

    @Mock
    private PiiScannerService piiScannerService;

    private KnowledgeGapService service;
    private RagPermissionContext context;
    private UUID userDeptId;

    @BeforeEach
    void setUp() {
        service = new KnowledgeGapService(knowledgeGapRepository, piiScannerService);
        userDeptId = UUID.randomUUID();
        context = new RagPermissionContext(UUID.randomUUID(), UUID.randomUUID(), Role.VIEWER, Set.of(userDeptId));
        when(piiScannerService.filterLlmOutput(anyString()))
                .thenAnswer(inv -> new OutputGuardrailResult(false, inv.getArgument(0), List.of()));
    }

    @Test
    void recordOrMergeGap_shouldIncrementFrequencyWhenSimilarOpenGapExists() {
        UUID existingGapId = UUID.randomUUID();
        float[] embedding = new float[]{1.0f, 0.0f};
        when(knowledgeGapRepository.findMostSimilarOpenGap(context.orgId(), embedding, 0.85d))
                .thenReturn(Optional.of(existingGapId));

        UUID result = service.recordOrMergeGap(context, null, "Chính sách gửi xe máy?", embedding);

        assertThat(result).isEqualTo(existingGapId);
        verify(knowledgeGapRepository).incrementFrequency(existingGapId);
        verify(knowledgeGapRepository, never()).insertOpenGap(any(), any(), anyString(), any(), any());
    }

    @Test
    void recordOrMergeGap_shouldInsertNewSanitizedGapWhenNoSimilarMatch() {
        UUID createdGapId = UUID.randomUUID();
        float[] embedding = new float[]{1.0f, 0.0f};
        when(knowledgeGapRepository.findMostSimilarOpenGap(context.orgId(), embedding, 0.85d))
                .thenReturn(Optional.empty());
        when(piiScannerService.filterLlmOutput("SĐT của tôi là 0901234567, hỏi gửi xe?"))
                .thenReturn(new OutputGuardrailResult(true, "SĐT của tôi là [REDACTED_PHONE], hỏi gửi xe?", List.of()));
        when(knowledgeGapRepository.insertOpenGap(
                eq(context.orgId()),
                eq(userDeptId),
                eq("SĐT của tôi là [REDACTED_PHONE], hỏi gửi xe?"),
                eq(embedding),
                eq(context.userId())
        )).thenReturn(createdGapId);

        UUID result = service.recordOrMergeGap(context, null, "SĐT của tôi là 0901234567, hỏi gửi xe?", embedding);

        assertThat(result).isEqualTo(createdGapId);
        verify(knowledgeGapRepository, never()).incrementFrequency(any());
    }
}
