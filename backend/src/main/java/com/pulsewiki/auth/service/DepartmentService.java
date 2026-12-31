package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.CreateDepartmentRequest;
import com.pulsewiki.auth.dto.request.UpdateDepartmentRequest;
import com.pulsewiki.auth.dto.response.DepartmentResponse;
import com.pulsewiki.auth.model.entity.DepartmentEntity;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class DepartmentService {

    private final DepartmentRepository departmentRepository;
    private final OrgQuotaService orgQuotaService;
    private final AuditEventService auditEventService;
    private final Clock clock;

    public DepartmentService(
            DepartmentRepository departmentRepository,
            OrgQuotaService orgQuotaService,
            AuditEventService auditEventService,
            Clock clock
    ) {
        this.departmentRepository = departmentRepository;
        this.orgQuotaService = orgQuotaService;
        this.auditEventService = auditEventService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<DepartmentResponse> list(UserPrincipal principal) {
        UUID orgId = requireOrgId(principal);
        return departmentRepository.findByOrgIdAndDeletedAtIsNullOrderByCreatedAtDesc(orgId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public DepartmentResponse create(UserPrincipal principal, CreateDepartmentRequest request) {
        UUID orgId = requireOrgId(principal);
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long activeCount = departmentRepository.countByOrgIdAndDeletedAtIsNull(orgId);
        if (activeCount >= limits.maxDepartments()) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "QUOTA_EXCEEDED",
                    "Công ty đã đạt giới hạn tối đa số lượng phòng ban của gói " + limits.planCode() + ".",
                    Map.of(
                            "quotaType", "DEPARTMENTS",
                            "limit", limits.maxDepartments(),
                            "used", activeCount
                    )
            );
        }

        String normalizedName = request.name().trim().replaceAll("\\s+", " ");
        if (departmentRepository.existsByOrgIdAndNameIgnoreCase(orgId, normalizedName)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_ALREADY_EXISTS",
                    "Tên phòng ban đã tồn tại trong công ty."
            );
        }

        DepartmentEntity dept = new DepartmentEntity();
        dept.setOrgId(orgId);
        dept.setName(normalizedName);
        dept.setDescription(trimToNull(request.description()));
        dept = departmentRepository.save(dept);

        auditEventService.record(
                orgId,
                principal.userId(),
                "CREATE_DEPARTMENT",
                "DEPARTMENT",
                dept.getId(),
                Map.of("departmentName", dept.getName())
        );

        return toResponse(dept);
    }

    @Transactional
    public DepartmentResponse update(UserPrincipal principal, UUID departmentId, UpdateDepartmentRequest request) {
        UUID orgId = requireOrgId(principal);
        DepartmentEntity dept = departmentRepository.findByIdAndOrgIdAndDeletedAtIsNull(departmentId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy phòng ban."
                ));

        String normalizedName = request.name().trim().replaceAll("\\s+", " ");
        if (departmentRepository.existsByOrgIdAndNameIgnoreCaseAndIdNot(orgId, normalizedName, departmentId)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_ALREADY_EXISTS",
                    "Tên phòng ban đã tồn tại trong công ty."
            );
        }

        dept.setName(normalizedName);
        dept.setDescription(trimToNull(request.description()));
        dept = departmentRepository.save(dept);

        auditEventService.record(
                orgId,
                principal.userId(),
                "UPDATE_DEPARTMENT",
                "DEPARTMENT",
                dept.getId(),
                Map.of("departmentName", dept.getName())
        );

        return toResponse(dept);
    }

    @Transactional
    public void softDelete(UserPrincipal principal, UUID departmentId) {
        UUID orgId = requireOrgId(principal);
        DepartmentEntity dept = departmentRepository.findByIdAndOrgIdAndDeletedAtIsNull(departmentId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy phòng ban."
                ));

        long activeDocs = departmentRepository.countActiveDocuments(orgId, departmentId);
        if (activeDocs > 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DEPARTMENT_HAS_ACTIVE_DOCS",
                    "Không thể xóa phòng ban đang chứa tài liệu hoạt động. Vui lòng di chuyển tài liệu trước.",
                    Map.of("activeDocumentCount", activeDocs)
            );
        }

        dept.setDeletedAt(clock.instant());
        departmentRepository.save(dept);

        auditEventService.record(
                orgId,
                principal.userId(),
                "DELETE_DEPARTMENT",
                "DEPARTMENT",
                dept.getId(),
                Map.of("departmentName", dept.getName())
        );
    }

    private UUID requireOrgId(UserPrincipal principal) {
        if (principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Tài khoản quản trị nền tảng không được thao tác dữ liệu nội bộ công ty."
            );
        }
        return principal.orgId();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private DepartmentResponse toResponse(DepartmentEntity dept) {
        return new DepartmentResponse(
                dept.getId(),
                dept.getOrgId(),
                dept.getName(),
                dept.getDescription(),
                dept.getCreatedAt()
        );
    }
}
