package com.pulsewiki.quality.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.quality.dto.response.HealthDashboardResponse;
import com.pulsewiki.quality.service.HealthDashboardService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller cung cấp API Health Dashboard (`GET /api/v1/dashboard/health`, UC-19, KAN-44).
 */
@RestController
@RequestMapping("/api/v1/dashboard")
public class HealthDashboardController {

    private final HealthDashboardService healthDashboardService;

    public HealthDashboardController(HealthDashboardService healthDashboardService) {
        this.healthDashboardService = healthDashboardService;
    }

    @GetMapping("/health")
    public ResponseEntity<HealthDashboardResponse> getHealth() {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(healthDashboardService.getHealth(principal));
    }
}
