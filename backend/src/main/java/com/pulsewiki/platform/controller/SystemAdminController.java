package com.pulsewiki.platform.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.PlanResponse;
import com.pulsewiki.platform.dto.request.ApproveEnterpriseRequestBody;
import com.pulsewiki.platform.dto.request.RejectEnterpriseRequestBody;
import com.pulsewiki.platform.dto.request.UpdatePlanConfigRequest;
import com.pulsewiki.platform.dto.request.UpdateTenantStatusRequest;
import com.pulsewiki.platform.dto.response.EnterpriseRequestResponse;
import com.pulsewiki.platform.dto.response.PlatformOverviewResponse;
import com.pulsewiki.platform.dto.response.PlatformTenantResponse;
import com.pulsewiki.platform.model.enums.EnterpriseRequestStatus;
import com.pulsewiki.platform.service.SystemAdminService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Controller Quản trị Nền tảng dành riêng cho {@code SYSTEM_ADMIN} (`/api/v1/platform/**`, KAN-171).
 */
@RestController
@RequestMapping("/api/v1/platform")
@PreAuthorize("hasRole('SYSTEM_ADMIN')")
public class SystemAdminController {

    private final SystemAdminService systemAdminService;

    public SystemAdminController(SystemAdminService systemAdminService) {
        this.systemAdminService = systemAdminService;
    }

    @GetMapping("/overview")
    public ResponseEntity<PlatformOverviewResponse> getOverview() {
        return ResponseEntity.ok(systemAdminService.getOverview(UserPrincipal.current()));
    }

    @GetMapping("/tenants")
    public ResponseEntity<List<PlatformTenantResponse>> listTenants() {
        return ResponseEntity.ok(systemAdminService.listTenants(UserPrincipal.current()));
    }

    @PatchMapping("/tenants/{orgId}/status")
    public ResponseEntity<PlatformTenantResponse> updateTenantStatus(
            @PathVariable UUID orgId,
            @Valid @RequestBody UpdateTenantStatusRequest request
    ) {
        return ResponseEntity.ok(systemAdminService.updateTenantStatus(UserPrincipal.current(), orgId, request));
    }

    @GetMapping("/plans")
    public ResponseEntity<List<PlanResponse>> listPlans() {
        return ResponseEntity.ok(systemAdminService.listPlans(UserPrincipal.current()));
    }

    @PutMapping("/plans/{code}")
    public ResponseEntity<PlanResponse> updatePlan(
            @PathVariable String code,
            @Valid @RequestBody UpdatePlanConfigRequest request
    ) {
        return ResponseEntity.ok(systemAdminService.updatePlan(UserPrincipal.current(), code, request));
    }

    @GetMapping("/enterprise-requests")
    public ResponseEntity<List<EnterpriseRequestResponse>> listEnterpriseRequests(
            @RequestParam(required = false) EnterpriseRequestStatus status
    ) {
        return ResponseEntity.ok(systemAdminService.listEnterpriseRequests(UserPrincipal.current(), status));
    }

    @PostMapping("/enterprise-requests/{id}/approve")
    public ResponseEntity<EnterpriseRequestResponse> approveEnterpriseRequest(
            @PathVariable UUID id,
            @Valid @RequestBody ApproveEnterpriseRequestBody body
    ) {
        return ResponseEntity.ok(systemAdminService.approveEnterpriseRequest(UserPrincipal.current(), id, body));
    }

    @PostMapping("/enterprise-requests/{id}/reject")
    public ResponseEntity<EnterpriseRequestResponse> rejectEnterpriseRequest(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) RejectEnterpriseRequestBody body
    ) {
        return ResponseEntity.ok(systemAdminService.rejectEnterpriseRequest(UserPrincipal.current(), id, body));
    }
}
