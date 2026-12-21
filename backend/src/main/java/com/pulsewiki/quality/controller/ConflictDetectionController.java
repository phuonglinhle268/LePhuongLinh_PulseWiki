package com.pulsewiki.quality.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.quality.dto.request.CheckImpactRequest;
import com.pulsewiki.quality.dto.response.CheckImpactResponse;
import com.pulsewiki.quality.service.ConflictDetectionService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller cung cấp API kiểm tra tác động &amp; phát hiện mâu thuẫn (`POST /api/v1/quality/check-impact`, KAN-42, UC-16).
 */
@RestController
@RequestMapping("/api/v1/quality")
public class ConflictDetectionController {

    private final ConflictDetectionService conflictDetectionService;

    public ConflictDetectionController(ConflictDetectionService conflictDetectionService) {
        this.conflictDetectionService = conflictDetectionService;
    }

    /**
     * Quét mâu thuẫn giữa nguồn thay đổi mới và các tài liệu hiện hành, tự động sinh {@code Change Proposal (PENDING)}.
     */
    @PostMapping("/check-impact")
    public ResponseEntity<CheckImpactResponse> checkImpact(@RequestBody CheckImpactRequest request) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(conflictDetectionService.checkImpact(principal, request));
    }
}
