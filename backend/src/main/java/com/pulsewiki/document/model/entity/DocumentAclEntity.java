package com.pulsewiki.document.model.entity;

import com.pulsewiki.document.model.enums.AclGranteeType;
import com.pulsewiki.document.model.enums.AclPermission;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Thực thể ánh xạ bảng {@code document_acl} — cấp quyền đọc/sửa tường minh cho tài liệu RESTRICTED hoặc liên phòng ban.
 */
@Entity
@Table(name = "document_acl")
public class DocumentAclEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "grantee_type", nullable = false, length = 20)
    private AclGranteeType granteeType;

    @Column(name = "grantee_id", nullable = false)
    private UUID granteeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "permission", nullable = false, length = 16)
    private AclPermission permission = AclPermission.READ;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public void setDocumentId(UUID documentId) {
        this.documentId = documentId;
    }

    public AclGranteeType getGranteeType() {
        return granteeType;
    }

    public void setGranteeType(AclGranteeType granteeType) {
        this.granteeType = granteeType;
    }

    public UUID getGranteeId() {
        return granteeId;
    }

    public void setGranteeId(UUID granteeId) {
        this.granteeId = granteeId;
    }

    public AclPermission getPermission() {
        return permission;
    }

    public void setPermission(AclPermission permission) {
        this.permission = permission;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
