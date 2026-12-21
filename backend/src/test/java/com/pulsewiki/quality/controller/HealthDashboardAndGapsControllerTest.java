package com.pulsewiki.quality.controller;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.quality.dto.response.HealthDashboardResponse;
import com.pulsewiki.quality.dto.response.KnowledgeGapItemResponse;
import com.pulsewiki.quality.dto.response.NotificationItemResponse;
import com.pulsewiki.quality.service.HealthDashboardService;
import com.pulsewiki.quality.service.KnowledgeGapAdminService;
import com.pulsewiki.quality.service.NotificationService;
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
 * WebMvc test cho {@link HealthDashboardController}, {@link NotificationController}
 * và {@link KnowledgeGapController} (KAN-44, UC-19).
 */
@WebMvcTest({HealthDashboardController.class, NotificationController.class, KnowledgeGapController.class})
@AutoConfigureMockMvc(addFilters = false)
class HealthDashboardAndGapsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private HealthDashboardService healthDashboardService;
    @MockitoBean
    private NotificationService notificationService;
    @MockitoBean
    private KnowledgeGapAdminService knowledgeGapAdminService;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void setAdminPrincipal() {
        UserPrincipal principal = new UserPrincipal(
                UUID.randomUUID(), UUID.randomUUID(), "admin@alpha.vn", "Admin", Role.COMPANY_ADMIN, 1, Set.of()
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @Test
    void healthDashboardAndNotificationsAndGaps_shouldReturn200() throws Exception {
        setAdminPrincipal();
        UUID notifId = UUID.randomUUID();
        UUID gapId = UUID.randomUUID();
        UUID resolvedDocId = UUID.randomUUID();

        when(healthDashboardService.getHealth(any())).thenReturn(
                new HealthDashboardResponse(10, 8, 80.0, 2, 1, 1, 3, List.of())
        );
        when(notificationService.listMyNotifications(any())).thenReturn(List.of(
                new NotificationItemResponse(notifId, "REVIEW_REMINDER", "Cần rà soát", null, false, Instant.now())
        ));
        when(knowledgeGapAdminService.listGaps(any(), any())).thenReturn(List.of(
                new KnowledgeGapItemResponse(gapId, null, "Gửi xe ở đâu?", 3, "OPEN", null, null, Instant.now())
        ));
        when(knowledgeGapAdminService.resolveGap(any(), eq(gapId), eq(resolvedDocId))).thenReturn(
                new KnowledgeGapItemResponse(gapId, null, "Gửi xe ở đâu?", 3, "RESOLVED", resolvedDocId, null, Instant.now())
        );
        when(knowledgeGapAdminService.dismissGap(any(), eq(gapId), eq("Ngoài phạm vi công ty"))).thenReturn(
                new KnowledgeGapItemResponse(gapId, null, "Gửi xe ở đâu?", 3, "DISMISSED", null, "Ngoài phạm vi công ty", Instant.now())
        );

        mockMvc.perform(get("/api/v1/dashboard/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verifiedPercentage").value(80.0))
                .andExpect(jsonPath("$.pendingProposalsCount").value(2))
                .andExpect(jsonPath("$.openKnowledgeGapsCount").value(3));

        mockMvc.perform(get("/api/v1/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(notifId.toString()));

        mockMvc.perform(post("/api/v1/notifications/{id}/read", notifId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/knowledge-gaps"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].frequency").value(3));

        mockMvc.perform(post("/api/v1/knowledge-gaps/{id}/resolve", gapId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resolvedDocumentId\":\"" + resolvedDocId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        mockMvc.perform(post("/api/v1/knowledge-gaps/{id}/dismiss", gapId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Ngoài phạm vi công ty\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISMISSED"));
    }
}
