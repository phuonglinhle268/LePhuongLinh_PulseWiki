package com.pulsewiki.quality.controller;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.quality.dto.request.ApproveProposalRequest;
import com.pulsewiki.quality.dto.request.BatchApproveProposalsRequest;
import com.pulsewiki.quality.dto.request.RejectProposalRequest;
import com.pulsewiki.quality.dto.response.BatchApproveResponse;
import com.pulsewiki.quality.dto.response.ChangeProposalResponse;
import com.pulsewiki.quality.model.enums.ProposalStatus;
import com.pulsewiki.quality.model.enums.ProposalType;
import com.pulsewiki.quality.service.ChangeProposalService;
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

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WebMvc test cho {@link ChangeProposalController} (KAN-43, UC-17).
 */
@WebMvcTest(ChangeProposalController.class)
@AutoConfigureMockMvc(addFilters = false)
class ChangeProposalControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChangeProposalService changeProposalService;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void setOwnerPrincipal() {
        UserPrincipal principal = new UserPrincipal(
                UUID.randomUUID(), UUID.randomUUID(), "owner.hr@alpha.vn", "Owner HR", Role.DOC_OWNER, 1, Set.of()
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @Test
    void listApproveBatchAndRecheck_shouldReturn200() throws Exception {
        setOwnerPrincipal();
        UUID proposalId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        UUID baseVerId = UUID.randomUUID();

        ChangeProposalResponse item = new ChangeProposalResponse(
                proposalId, docId, "Quy trình Công tác phí", baseVerId, null,
                ProposalType.CONFLICT, "Lý do", "Cũ", "Mới",
                ProposalStatus.APPROVED, 1, null, null, Instant.now(), Instant.now()
        );

        when(changeProposalService.listProposals(any(), any())).thenReturn(List.of(item));
        when(changeProposalService.approve(any(), eq(proposalId), any(ApproveProposalRequest.class))).thenReturn(item);
        when(changeProposalService.batchApprove(any(), any(BatchApproveProposalsRequest.class)))
                .thenReturn(new BatchApproveResponse(List.of(proposalId), List.of()));
        when(changeProposalService.recheck(any(), eq(proposalId))).thenReturn(item);

        mockMvc.perform(get("/api/v1/change-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(proposalId.toString()));

        mockMvc.perform(post("/api/v1/change-proposals/{id}/approve", proposalId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedLockVersion\":0,\"reviewNote\":\"OK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        mockMvc.perform(post("/api/v1/triage/batch-approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"proposalIds\":[\"" + proposalId + "\"],\"reviewNote\":\"Duyệt\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedIds[0]").value(proposalId.toString()));

        mockMvc.perform(post("/api/v1/change-proposals/{id}/recheck", proposalId))
                .andExpect(status().isOk());
    }

    @Test
    void reject_shouldReturn400WhenReviewNoteShorterThan10Chars() throws Exception {
        setOwnerPrincipal();
        UUID proposalId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/change-proposals/{id}/reject", proposalId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewNote\":\"ngắn\",\"expectedLockVersion\":0}"))
                .andExpect(status().isBadRequest());

        when(changeProposalService.reject(any(), eq(proposalId), any(RejectProposalRequest.class)))
                .thenReturn(new ChangeProposalResponse(
                        proposalId, UUID.randomUUID(), "Doc", UUID.randomUUID(), null,
                        ProposalType.CONFLICT, "Lý do", "Cũ", "Mới",
                        ProposalStatus.REJECTED, 1, null, "Lý do hợp lệ dài hơn 10 ký tự", Instant.now(), Instant.now()
                ));

        mockMvc.perform(post("/api/v1/change-proposals/{id}/reject", proposalId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewNote\":\"Lý do hợp lệ dài hơn 10 ký tự\",\"expectedLockVersion\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }
}
