package com.pulsewiki.auth.controller;

import com.pulsewiki.auth.dto.request.ChangePasswordRequest;
import com.pulsewiki.auth.dto.request.JoinRequestCreateRequest;
import com.pulsewiki.auth.dto.request.LoginRequest;
import com.pulsewiki.auth.dto.request.RefreshTokenRequest;
import com.pulsewiki.auth.dto.request.RegisterWorkspaceRequest;
import com.pulsewiki.auth.dto.response.AuthTokenResponse;
import com.pulsewiki.auth.dto.response.ChangePasswordResponse;
import com.pulsewiki.auth.dto.response.JoinRequestResponse;
import com.pulsewiki.auth.dto.response.RegisterWorkspaceResponse;
import com.pulsewiki.auth.dto.response.UserProfileResponse;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.AuthService;
import com.pulsewiki.auth.service.JoinRequestService;
import com.pulsewiki.auth.service.WorkspaceRegistrationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final WorkspaceRegistrationService workspaceRegistrationService;
    private final JoinRequestService joinRequestService;

    public AuthController(
            AuthService authService,
            WorkspaceRegistrationService workspaceRegistrationService,
            JoinRequestService joinRequestService
    ) {
        this.authService = authService;
        this.workspaceRegistrationService = workspaceRegistrationService;
        this.joinRequestService = joinRequestService;
    }

    @PostMapping("/register-workspace")
    public ResponseEntity<RegisterWorkspaceResponse> registerWorkspace(
            @Valid @RequestBody RegisterWorkspaceRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workspaceRegistrationService.registerWorkspace(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthTokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthTokenResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @PostMapping("/change-password")
    public ResponseEntity<ChangePasswordResponse> changePassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request
    ) {
        return ResponseEntity.ok(authService.changePassword(principal, request));
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(authService.getCurrentProfile(principal));
    }

    /**
     * Nhân viên mới gửi yêu cầu xin gia nhập công ty theo mã mời công khai (KAN-167 / UC-00).
     */
    @PostMapping("/join-request")
    public ResponseEntity<JoinRequestResponse> submitJoinRequest(
            @Valid @RequestBody JoinRequestCreateRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(joinRequestService.submitJoinRequest(request));
    }
}
