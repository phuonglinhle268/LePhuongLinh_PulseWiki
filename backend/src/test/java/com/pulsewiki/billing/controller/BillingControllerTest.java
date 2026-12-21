package com.pulsewiki.billing.controller;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.request.UpgradePlanRequest;
import com.pulsewiki.billing.dto.response.BillingSubscriptionResponse;
import com.pulsewiki.billing.dto.response.BillingUsageResponse;
import com.pulsewiki.billing.dto.response.PlanResponse;
import com.pulsewiki.billing.model.enums.BillingCycle;
import com.pulsewiki.billing.model.enums.SubscriptionStatus;
import com.pulsewiki.billing.service.BillingService;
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
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WebMvc test cho {@link BillingController} (KAN-46, M8).
 */
@WebMvcTest(BillingController.class)
@AutoConfigureMockMvc(addFilters = false)
class BillingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BillingService billingService;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void plansSubscriptionUsageAndUpgrade_shouldReturn200() throws Exception {
        UserPrincipal admin = new UserPrincipal(
                UUID.randomUUID(), UUID.randomUUID(), "admin@alpha.vn", "Admin", Role.COMPANY_ADMIN, 1, Set.of()
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, admin.getAuthorities())
        );

        when(billingService.listPlans()).thenReturn(List.of(
                new PlanResponse(UUID.randomUUID(), "FREE", "Miễn phí", 0, 0, 5, 2, 50, 10, 50),
                new PlanResponse(UUID.randomUUID(), "PRO", "Chuyên nghiệp", 590000, 5900000, 50, 10, 500, 500, 500),
                new PlanResponse(UUID.randomUUID(), "BUSINESS", "Doanh nghiệp", 1490000, 14900000, 500, 50, 10000, 2048, 5000)
        ));
        when(billingService.getSubscription(any())).thenReturn(new BillingSubscriptionResponse(
                "PRO", "Chuyên nghiệp", BillingCycle.MONTHLY, SubscriptionStatus.ACTIVE,
                0, 0, 0, 50, 10, 500, 500, 500, Instant.now()
        ));
        when(billingService.getUsage(any())).thenReturn(new BillingUsageResponse(
                "PRO", 5, 50, 3, 10, 12, 500, 145, 500, 512000, 10, 500
        ));
        when(billingService.upgradeMockPlan(any(), any(UpgradePlanRequest.class))).thenReturn(new BillingSubscriptionResponse(
                "BUSINESS", "Doanh nghiệp", BillingCycle.YEARLY, SubscriptionStatus.ACTIVE,
                20, 0, 0, 520, 50, 10000, 2048, 5000, Instant.now()
        ));

        mockMvc.perform(get("/api/v1/billing/plans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[2].maxStorageGb").value(2048));

        mockMvc.perform(get("/api/v1/billing/subscription"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("PRO"));

        mockMvc.perform(get("/api/v1/billing/usage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storageUsedMb").value(145))
                .andExpect(jsonPath("$.maxStorageGb").value(500));

        mockMvc.perform(post("/api/v1/billing/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"BUSINESS\",\"billingCycle\":\"YEARLY\",\"extraSeats\":20,\"extraStorageGb\":0,\"extraAiQuota\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("BUSINESS"))
                .andExpect(jsonPath("$.maxMembers").value(520));
    }
}
