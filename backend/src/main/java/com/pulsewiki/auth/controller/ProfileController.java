package com.pulsewiki.auth.controller;

import com.pulsewiki.auth.dto.request.UpdateProfileRequest;
import com.pulsewiki.auth.dto.response.ProfileResponse;
import com.pulsewiki.auth.dto.response.RevokeSessionsResponse;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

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
     * Cập nhật họ tên hiển thị và đường dẫn ảnh đại diện (tùy chọn) của chính người dùng đang đăng nhập.
     */
    @PutMapping
    public ResponseEntity<ProfileResponse> updateProfile(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        return ResponseEntity.ok(profileService.updateProfile(principal, request));
    }

    /**
     * Tải lên ảnh đại diện cá nhân (PNG/JPEG/WEBP, tối đa 2MB).
     */
    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ProfileResponse> uploadAvatar(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestPart("file") MultipartFile file
    ) {
        return ResponseEntity.ok(profileService.uploadAvatar(principal, file));
    }

    /**
     * Phục vụ tệp ảnh đại diện đã tải lên.
     */
    @GetMapping("/avatar/{userId}/{fileName}")
    public ResponseEntity<byte[]> getAvatar(
            @PathVariable UUID userId,
            @PathVariable String fileName
    ) {
        ProfileService.LoadedAvatar loaded = profileService.loadAvatar(userId, fileName);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(loaded.mediaType()))
                .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS))
                .body(loaded.content());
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
