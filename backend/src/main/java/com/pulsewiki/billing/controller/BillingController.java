package com.pulsewiki.billing.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.request.UpgradePlanRequest;
import com.pulsewiki.billing.dto.response.BillingSubscriptionResponse;
import com.pulsewiki.billing.dto.response.BillingUsageResponse;
import com.pulsewiki.billing.dto.response.PlanResponse;
import com.pulsewiki.billing.service.BillingService;
import com.pulsewiki.platform.dto.request.CreateEnterpriseRequestBody;
import com.pulsewiki.platform.dto.response.EnterpriseRequestResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Controller cung cấp API bảng giá, thuê bao, mức sử dụng và nâng cấp gói mock (`/api/v1/billing/**`, KAN-46).
 */
@RestController
@RequestMapping("/api/v1/billing")
public class BillingController {

    private final BillingService billingService;

    public BillingController(BillingService billingService) {
        this.billingService = billingService;
    }

    @GetMapping("/plans")
    public ResponseEntity<List<PlanResponse>> listPlans() {
        return ResponseEntity.ok(billingService.listPlans());
    }

    @GetMapping("/subscription")
    public ResponseEntity<BillingSubscriptionResponse> getSubscription() {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(billingService.getSubscription(principal));
    }

    @GetMapping("/usage")
    public ResponseEntity<BillingUsageResponse> getUsage() {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(billingService.getUsage(principal));
    }

    @PostMapping("/upgrade")
    public ResponseEntity<BillingSubscriptionResponse> upgradeMockPlan(
            @Valid @RequestBody UpgradePlanRequest request
    ) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(billingService.upgradeMockPlan(principal, request));
    }

    @PostMapping("/enterprise-request")
    public ResponseEntity<EnterpriseRequestResponse> submitEnterpriseRequest(
            @Valid @RequestBody CreateEnterpriseRequestBody request
    ) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(billingService.submitEnterpriseRequest(principal, request));
    }

    @GetMapping("/enterprise-requests")
    public ResponseEntity<List<EnterpriseRequestResponse>> listOrgEnterpriseRequests() {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(billingService.listOrgEnterpriseRequests(principal));
    }
}
