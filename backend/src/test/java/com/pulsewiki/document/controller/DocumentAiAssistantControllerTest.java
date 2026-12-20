package com.pulsewiki.document.controller;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.document.dto.response.DiffChangeType;
import com.pulsewiki.document.dto.response.DiffLineItem;
import com.pulsewiki.document.dto.response.DocumentAiSummaryResponse;
import com.pulsewiki.document.dto.response.DocumentCompareResponse;
import com.pulsewiki.document.service.DocumentCompareService;
import com.pulsewiki.document.service.DocumentSummaryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WebMvc test cho {@link DocumentAiAssistantController} (KAN-39, UC-14).
 */
@WebMvcTest(DocumentAiAssistantController.class)
@AutoConfigureMockMvc(addFilters = false)
class DocumentAiAssistantControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DocumentSummaryService documentSummaryService;

    @MockitoBean
    private DocumentCompareService documentCompareService;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void summarize_shouldReturn200WithCachedSummary() throws Exception {
        UserPrincipal principal = new UserPrincipal(
                UUID.randomUUID(), UUID.randomUUID(), "viewer@alpha.vn", "Viewer", Role.VIEWER, 1, Set.of()
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );

        UUID docId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        when(documentSummaryService.summarize(eq(principal), eq(docId), isNull()))
                .thenReturn(new DocumentAiSummaryResponse(docId, versionId, "v1.0", "- Ý chính 1", true));

        mockMvc.perform(post("/api/v1/documents/{id}/summarize", docId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value(docId.toString()))
                .andExpect(jsonPath("$.versionId").value(versionId.toString()))
                .andExpect(jsonPath("$.versionLabel").value("v1.0"))
                .andExpect(jsonPath("$.summary").value("- Ý chính 1"))
                .andExpect(jsonPath("$.cached").value(true));
    }

    @Test
    void compare_shouldReturn200WithLineDiffAndSemanticSummary() throws Exception {
        UserPrincipal principal = new UserPrincipal(
                UUID.randomUUID(), UUID.randomUUID(), "viewer@alpha.vn", "Viewer", Role.VIEWER, 1, Set.of()
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );

        UUID docId = UUID.randomUUID();
        UUID v1Id = UUID.randomUUID();
        UUID v2Id = UUID.randomUUID();
        when(documentCompareService.compare(eq(principal), eq(docId), eq(v1Id), eq(v2Id)))
                .thenReturn(new DocumentCompareResponse(
                        docId, v1Id, "v1.0", v2Id, "v2.0",
                        1, 1,
                        List.of(new DiffLineItem(DiffChangeType.ADDED, null, 1, "Nội dung mới")),
                        "Tăng hạn mức lên 1.500.000 VNĐ.",
                        null
                ));

        mockMvc.perform(get("/api/v1/documents/{id}/compare", docId)
                        .param("fromVersionId", v1Id.toString())
                        .param("toVersionId", v2Id.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fromVersionLabel").value("v1.0"))
                .andExpect(jsonPath("$.toVersionLabel").value("v2.0"))
                .andExpect(jsonPath("$.addedLines").value(1))
                .andExpect(jsonPath("$.removedLines").value(1))
                .andExpect(jsonPath("$.semanticSummary").value("Tăng hạn mức lên 1.500.000 VNĐ."));
    }
}
