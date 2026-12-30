package com.pulsewiki.auth.controller;

import com.pulsewiki.auth.dto.request.UpdateProfileRequest;
import com.pulsewiki.auth.dto.response.ProfileResponse;
import com.pulsewiki.auth.dto.response.RevokeSessionsResponse;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller quản lý Hồ sơ Cá nhân và Thu hồi phiên đăng nhập cho mọi vai trò đã xác thực (KAN-161).
 */
@RestController
@RequestMapping("/api/v1/profile")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    /**
     * Lấy thông tin hồ sơ cá nhân của tài khoản đang đăng nhập.
     */
    @GetMapping
    public ResponseEntity<ProfileResponse> getProfile(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(profileService.getProfile(principal));
    }

    /**
     * Cập nhật họ tên hiển thị của chính người dùng đang đăng nhập.
     */
    @PutMapping
    public ResponseEntity<ProfileResponse> updateProfile(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        return ResponseEntity.ok(profileService.updateProfile(principal, request));
    }

    /**
     * Thu hồi toàn bộ phiên đăng nhập hiện có trên các thiết bị khác (tăng {@code token_version + 1}).
     */
    @PostMapping("/revoke-sessions")
    public ResponseEntity<RevokeSessionsResponse> revokeSessions(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(profileService.revokeAllSessions(principal));
    }
}
