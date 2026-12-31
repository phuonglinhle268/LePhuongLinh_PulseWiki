package com.pulsewiki.auth.controller;

import com.pulsewiki.auth.dto.request.ApproveJoinRequestBody;
import com.pulsewiki.auth.dto.request.RejectJoinRequestBody;
import com.pulsewiki.auth.dto.response.JoinRequestResponse;
import com.pulsewiki.auth.dto.response.UserMemberResponse;
import com.pulsewiki.auth.model.enums.JoinRequestStatus;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.JoinRequestService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Controller duyệt yêu cầu gia nhập công ty bằng mã mời ({@code /api/v1/join-requests}, KAN-167).
 */
@RestController
@RequestMapping("/api/v1/join-requests")
@PreAuthorize("hasRole('COMPANY_ADMIN')")
public class JoinRequestController {

    private final JoinRequestService joinRequestService;

    public JoinRequestController(JoinRequestService joinRequestService) {
        this.joinRequestService = joinRequestService;
    }

    @GetMapping
    public ResponseEntity<List<JoinRequestResponse>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) JoinRequestStatus status
    ) {
        return ResponseEntity.ok(joinRequestService.listJoinRequests(principal, status));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<UserMemberResponse> approve(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody ApproveJoinRequestBody body
    ) {
        return ResponseEntity.ok(joinRequestService.approveJoinRequest(principal, id, body));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<JoinRequestResponse> reject(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) RejectJoinRequestBody body
    ) {
        return ResponseEntity.ok(joinRequestService.rejectJoinRequest(principal, id, body));
    }

    /**
     * Xóa bản ghi lịch sử yêu cầu gia nhập đã xử lý (KAN-170).
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteHistory(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id
    ) {
        joinRequestService.deleteProcessedJoinRequest(principal, id);
        return ResponseEntity.noContent().build();
    }
}
