package com.pulsewiki.auth.controller;

import com.pulsewiki.auth.dto.request.UpdateOrgSettingsRequest;
import com.pulsewiki.auth.dto.response.OrgSettingsResponse;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.OrgSettingsService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orgs/settings")
public class OrgSettingsController {

    private final OrgSettingsService orgSettingsService;

    public OrgSettingsController(OrgSettingsService orgSettingsService) {
        this.orgSettingsService = orgSettingsService;
    }

    @GetMapping
    public ResponseEntity<OrgSettingsResponse> getSettings(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(orgSettingsService.getSettings(principal));
    }

    @PutMapping
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<OrgSettingsResponse> updateSettings(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateOrgSettingsRequest request
    ) {
        return ResponseEntity.ok(orgSettingsService.updateSettings(principal, request));
    }

    /** Tạo lại mã mời công ty mới (KAN-167). */
    @PostMapping("/rotate-join-code")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<OrgSettingsResponse> rotateJoinCode(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(orgSettingsService.rotateJoinCode(principal));
    }
}
