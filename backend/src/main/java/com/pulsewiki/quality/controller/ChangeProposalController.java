package com.pulsewiki.quality.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.quality.dto.request.ApproveProposalRequest;
import com.pulsewiki.quality.dto.request.BatchApproveProposalsRequest;
import com.pulsewiki.quality.dto.request.RejectProposalRequest;
import com.pulsewiki.quality.dto.response.BatchApproveResponse;
import com.pulsewiki.quality.dto.response.ChangeProposalResponse;
import com.pulsewiki.quality.model.enums.ProposalStatus;
import com.pulsewiki.quality.service.ChangeProposalService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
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
 * Controller quản lý hàng đợi &amp; phê duyệt {@code Change Proposal} (`UC-17`, `KAN-43`):
 * {@code GET /api/v1/change-proposals}, {@code approve}, {@code batch-approve}, {@code reject}, {@code recheck}.
 */
@RestController
@RequestMapping("/api/v1")
public class ChangeProposalController {

    private final ChangeProposalService changeProposalService;

    public ChangeProposalController(ChangeProposalService changeProposalService) {
        this.changeProposalService = changeProposalService;
    }

    @GetMapping("/change-proposals")
    public ResponseEntity<List<ChangeProposalResponse>> listProposals(
            @RequestParam(required = false) ProposalStatus status
    ) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(changeProposalService.listProposals(principal, status));
    }

    @PostMapping("/change-proposals/{id}/approve")
    public ResponseEntity<ChangeProposalResponse> approve(
            @PathVariable UUID id,
            @RequestBody(required = false) ApproveProposalRequest request
    ) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(changeProposalService.approve(principal, id, request));
    }

    @PostMapping("/triage/batch-approve")
    public ResponseEntity<BatchApproveResponse> batchApprove(
            @Valid @RequestBody BatchApproveProposalsRequest request
    ) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(changeProposalService.batchApprove(principal, request));
    }

    @PostMapping("/change-proposals/{id}/reject")
    public ResponseEntity<ChangeProposalResponse> reject(
            @PathVariable UUID id,
            @Valid @RequestBody RejectProposalRequest request
    ) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(changeProposalService.reject(principal, id, request));
    }

    @PostMapping("/change-proposals/{id}/recheck")
    public ResponseEntity<ChangeProposalResponse> recheck(@PathVariable UUID id) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(changeProposalService.recheck(principal, id));
    }
}
