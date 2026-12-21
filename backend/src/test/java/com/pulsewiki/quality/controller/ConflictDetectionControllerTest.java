package com.pulsewiki.quality.controller;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.quality.dto.request.CheckImpactRequest;
import com.pulsewiki.quality.dto.response.CheckImpactResponse;
import com.pulsewiki.quality.dto.response.DetectedProposalSummary;
import com.pulsewiki.quality.model.enums.ProposalStatus;
import com.pulsewiki.quality.model.enums.ProposalType;
import com.pulsewiki.quality.service.ConflictDetectionService;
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
 * WebMvc test cho {@link ConflictDetectionController} (KAN-42, UC-16).
 */
@WebMvcTest(ConflictDetectionController.class)
@AutoConfigureMockMvc(addFilters = false)
class ConflictDetectionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ConflictDetectionService conflictDetectionService;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void checkImpact_shouldReturn200WithDetectedProposals() throws Exception {
        UserPrincipal principal = new UserPrincipal(
                UUID.randomUUID(), UUID.randomUUID(), "editor@alpha.vn", "Editor", Role.EDITOR, 1, Set.of()
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );

        UUID proposalId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        when(conflictDetectionService.checkImpact(any(UserPrincipal.class), any(CheckImpactRequest.class)))
                .thenReturn(new CheckImpactResponse(
                        1,
                        List.of(new DetectedProposalSummary(
                                proposalId, docId, "Quy trình Công tác phí",
                                ProposalType.CONFLICT, ProposalStatus.PENDING,
                                "Mâu thuẫn hạn mức", false
                        ))
                ));

        mockMvc.perform(post("/api/v1/quality/check-impact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceTitle": "Thông báo mới",
                                  "sourceText": "Hạn mức khách sạn tối đa 1.800.000 VNĐ/đêm."
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scannedDocumentsCount").value(1))
                .andExpect(jsonPath("$.proposals[0].proposalId").value(proposalId.toString()))
                .andExpect(jsonPath("$.proposals[0].proposalType").value("CONFLICT"))
                .andExpect(jsonPath("$.proposals[0].status").value("PENDING"));
    }
}
