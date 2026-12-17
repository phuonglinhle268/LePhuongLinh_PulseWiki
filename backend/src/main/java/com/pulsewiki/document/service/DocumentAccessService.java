package com.pulsewiki.document.service;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.entity.DocumentAclEntity;
import com.pulsewiki.document.model.entity.DocumentEntity;
import com.pulsewiki.document.model.enums.AclGranteeType;
import com.pulsewiki.document.model.enums.AclPermission;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.document.repository.DocumentAclRepository;
import com.pulsewiki.document.repository.DocumentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Dịch vụ kiểm tra quyền đọc, sửa và quản trị tài liệu dùng chung cho toàn phân hệ Document (KAN-24..26).
 *
 * <p>Thực thi nghiêm ngặt Quy tắc bất biến #1 (`BR-SEC-01`):
 * - `SYSTEM_ADMIN` bị chặn đọc/sửa tài liệu của mọi công ty.
 * - Tài liệu không tồn tại hoặc thuộc công ty khác luôn trả `404 RESOURCE_NOT_FOUND` (chống IDOR).
 * - Kiểm tra 3 mức bảo mật `PUBLIC_ORG`, `DEPARTMENT`, `RESTRICTED` kết hợp `document_acl`.
 */
@Service
public class DocumentAccessService {

    private final DocumentRepository documentRepository;
    private final DocumentAclRepository documentAclRepository;

    public DocumentAccessService(
            DocumentRepository documentRepository,
            DocumentAclRepository documentAclRepository
    ) {
        this.documentRepository = documentRepository;
        this.documentAclRepository = documentAclRepository;
    }

    /**
     * Xác minh người dùng thuộc một công ty hợp lệ (chặn SYSTEM_ADMIN truy cập dữ liệu tenant).
     */
    public UUID requireCompanyOrgId(UserPrincipal principal) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Quản trị viên nền tảng không có quyền truy cập tài liệu của tổ chức."
            );
        }
        return principal.orgId();
    }

    /**
     * Tải tài liệu đang hoạt động trong đúng {@code orgId} của người dùng; trả 404 nếu không thấy hoặc khác org.
     */
    public DocumentEntity loadActiveDocumentInOrg(UUID documentId, UUID orgId) {
        return documentRepository.findByIdAndOrgIdAndDeletedAtIsNull(documentId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy tài liệu."
                ));
    }

    /**
     * Kiểm tra người dùng có quyền đọc tài liệu hay không (dùng cho cả danh sách và chi tiết).
     */
    public boolean canRead(UserPrincipal principal, DocumentEntity doc, List<DocumentAclEntity> aclEntries) {
        if (principal.isSystemAdmin() || principal.orgId() == null || !principal.orgId().equals(doc.getOrgId())) {
            return false;
        }
        if (doc.getStatus() == DocumentStatus.DELETED || doc.getDeletedAt() != null) {
            return false;
        }
        if (principal.role() == Role.COMPANY_ADMIN || doc.getOwnerId().equals(principal.userId())) {
            return true;
        }

        boolean hasExplicitReadAcl = hasAcl(principal, aclEntries, AclPermission.READ)
                || hasAcl(principal, aclEntries, AclPermission.EDIT);

        // Bản nháp chưa xuất bản chỉ hiển thị cho Owner, Company Admin, người được chia sẻ EDIT ACL,
        // hoặc Doc Owner / Editor cùng phòng ban (Viewer không xem được bản nháp chưa duyệt).
        if (doc.getStatus() == DocumentStatus.DRAFT) {
            if (principal.role() == Role.VIEWER) {
                return hasAcl(principal, aclEntries, AclPermission.EDIT);
            }
            if (doc.getSecurityLevel() == SecurityLevel.RESTRICTED) {
                return hasExplicitReadAcl;
            }
            return principal.departmentIds().contains(doc.getDepartmentId()) || hasExplicitReadAcl;
        }

        return switch (doc.getSecurityLevel()) {
            case PUBLIC_ORG -> true;
            case DEPARTMENT -> principal.departmentIds().contains(doc.getDepartmentId()) || hasExplicitReadAcl;
            case RESTRICTED -> hasExplicitReadAcl;
        };
    }

    /**
     * Bắt buộc người dùng phải có quyền đọc tài liệu, ngược lại ném 403 AUTH_FORBIDDEN.
     */
    public List<DocumentAclEntity> assertCanRead(UserPrincipal principal, DocumentEntity doc) {
        List<DocumentAclEntity> aclEntries = documentAclRepository.findByDocumentIdOrderByCreatedAtAsc(doc.getId());
        if (!canRead(principal, doc, aclEntries)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Bạn không có quyền xem tài liệu này."
            );
        }
        return aclEntries;
    }

    /**
     * Kiểm tra quyền chỉnh sửa nội dung / metadata tài liệu (chặn VIEWER).
     */
    public List<DocumentAclEntity> assertCanEdit(UserPrincipal principal, DocumentEntity doc) {
        if (principal.isSystemAdmin() || principal.role() == Role.VIEWER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Bạn không có quyền chỉnh sửa tài liệu."
            );
        }
        List<DocumentAclEntity> aclEntries = documentAclRepository.findByDocumentIdOrderByCreatedAtAsc(doc.getId());
        if (principal.role() == Role.COMPANY_ADMIN || doc.getOwnerId().equals(principal.userId())) {
            return aclEntries;
        }
        boolean hasEditAcl = hasAcl(principal, aclEntries, AclPermission.EDIT);
        if (doc.getSecurityLevel() == SecurityLevel.RESTRICTED) {
            if (!hasEditAcl) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "AUTH_FORBIDDEN",
                        "Tài liệu mật chỉ cho phép chủ sở hữu hoặc người được cấp quyền chỉnh sửa."
                );
            }
            return aclEntries;
        }
        if (!principal.departmentIds().contains(doc.getDepartmentId()) && !hasEditAcl) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Bạn chỉ có quyền chỉnh sửa tài liệu thuộc phòng ban mình phụ trách."
            );
        }
        return aclEntries;
    }

    /**
     * Kiểm tra quyền quản trị nâng cao (phân quyền ACL, xuất bản/lưu trữ/xóa): chỉ COMPANY_ADMIN, DOC_OWNER hoặc owner tài liệu.
     */
    public void assertCanManageGovernance(UserPrincipal principal, DocumentEntity doc) {
        if (principal.isSystemAdmin() || principal.role() == Role.VIEWER || principal.role() == Role.EDITOR) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Chỉ Quản trị công ty hoặc Chủ tài liệu mới được thực hiện thao tác quản trị này."
            );
        }
        if (principal.role() == Role.COMPANY_ADMIN || doc.getOwnerId().equals(principal.userId())) {
            return;
        }
        if (principal.role() == Role.DOC_OWNER && principal.departmentIds().contains(doc.getDepartmentId())) {
            return;
        }
        throw new ApiException(
                HttpStatus.FORBIDDEN,
                "AUTH_FORBIDDEN",
                "Bạn không phụ trách phòng ban của tài liệu này."
        );
    }

    private boolean hasAcl(UserPrincipal principal, List<DocumentAclEntity> aclEntries, AclPermission permission) {
        for (DocumentAclEntity acl : aclEntries) {
            if (acl.getPermission() != permission) {
                continue;
            }
            if (acl.getGranteeType() == AclGranteeType.USER && acl.getGranteeId().equals(principal.userId())) {
                return true;
            }
            if (acl.getGranteeType() == AclGranteeType.DEPARTMENT
                    && principal.departmentIds().contains(acl.getGranteeId())) {
                return true;
            }
        }
        return false;
    }
}
