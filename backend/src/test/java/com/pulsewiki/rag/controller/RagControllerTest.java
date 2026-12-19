package com.pulsewiki.rag.controller;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.rag.dto.request.RagAskRequest;
import com.pulsewiki.rag.dto.response.RagAskResponse;
import com.pulsewiki.rag.dto.response.RagCitationResponse;
import com.pulsewiki.rag.service.RagService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WebMvc test cho {@link RagController} (KAN-36):
 * kiểm tra hợp đồng API {@code POST /api/v1/rag/ask}, validation câu hỏi ({@code <= 1000} ký tự) và định dạng JSON.
 */
@WebMvcTest(RagController.class)
@AutoConfigureMockMvc(addFilters = false)
class RagControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RagService ragService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void ask_shouldReturn200WithCitations() throws Exception {
        UserPrincipal principal = new UserPrincipal(
                UUID.randomUUID(), UUID.randomUUID(), "user@alphatech.vn", "Alpha User", Role.VIEWER, 1, Set.of()
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );

        UUID docId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        RagAskResponse mockResponse = new RagAskResponse(
                "Nhân viên được nghỉ 12 ngày/năm [1].",
                List.of(new RagCitationResponse(
                        1, docId, versionId, "Chính sách nghỉ phép", "v1.0", 1, "Điều 1",
                        "Nhân viên được nghỉ 12 ngày/năm.", DocumentStatus.VERIFIED, null, 0.92d
                )),
                null,
                null,
                true
        );
        when(ragService.ask(any(UserPrincipal.class), any(RagAskRequest.class))).thenReturn(mockResponse);

        mockMvc.perform(post("/api/v1/rag/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "Chính sách nghỉ phép năm bao nhiêu ngày?"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Nhân viên được nghỉ 12 ngày/năm [1]."))
                .andExpect(jsonPath("$.hasSufficientEvidence").value(true))
                .andExpect(jsonPath("$.citations[0].index").value(1))
                .andExpect(jsonPath("$.citations[0].documentId").value(docId.toString()))
                .andExpect(jsonPath("$.citations[0].status").value("VERIFIED"));
    }

    @Test
    void ask_shouldReturn400WhenQuestionBlankOrExceeds1000Chars() throws Exception {
        mockMvc.perform(post("/api/v1/rag/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "   "
                                }
                                """))
                .andExpect(status().isBadRequest());

        String tooLong = "a".repeat(1001);
        mockMvc.perform(post("/api/v1/rag/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest());
    }
}
