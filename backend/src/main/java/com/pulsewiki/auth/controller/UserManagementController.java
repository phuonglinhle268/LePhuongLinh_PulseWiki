package com.pulsewiki.auth.controller;

import com.pulsewiki.auth.dto.request.CreateUserRequest;
import com.pulsewiki.auth.dto.request.OffboardUserRequest;
import com.pulsewiki.auth.dto.request.UpdateUserRequest;
import com.pulsewiki.auth.dto.response.CsvImportResponse;
import com.pulsewiki.auth.dto.response.OffboardUserResponse;
import com.pulsewiki.auth.dto.response.UserMemberResponse;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.UserCsvImportService;
import com.pulsewiki.auth.service.UserManagementService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('COMPANY_ADMIN')")
public class UserManagementController {

    private final UserManagementService userManagementService;
    private final UserCsvImportService userCsvImportService;

    public UserManagementController(
            UserManagementService userManagementService,
            UserCsvImportService userCsvImportService
    ) {
        this.userManagementService = userManagementService;
        this.userCsvImportService = userCsvImportService;
    }

    @GetMapping
    public ResponseEntity<List<UserMemberResponse>> list(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(userManagementService.listUsers(principal));
    }

    @PostMapping
    public ResponseEntity<UserMemberResponse> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateUserRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(userManagementService.createUser(principal, request));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<UserMemberResponse> update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserRequest request
    ) {
        return ResponseEntity.ok(userManagementService.updateUser(principal, id, request));
    }

    /**
     * Import danh sách nhân sự hàng loạt từ tệp CSV (KAN-167 / UC-03).
     */
    @PostMapping(value = "/import-csv", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<CsvImportResponse> importCsv(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "defaultPassword", required = false) String defaultPassword
    ) {
        return ResponseEntity.ok(userCsvImportService.importCsv(principal, file, defaultPassword));
    }

    /**
     * Vô hiệu hóa nhân sự (Offboarding) và bàn giao hàng loạt tài liệu sang người nhận hợp lệ (KAN-166 / UC-03).
     */
    @PostMapping("/{id}/offboard")
    public ResponseEntity<OffboardUserResponse> offboard(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @RequestBody(required = false) OffboardUserRequest request
    ) {
        return ResponseEntity.ok(userManagementService.offboardUser(principal, id, request));
    }
}
