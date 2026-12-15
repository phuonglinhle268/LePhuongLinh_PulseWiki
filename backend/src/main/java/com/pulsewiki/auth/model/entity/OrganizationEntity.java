package com.pulsewiki.auth.model.entity;

import com.pulsewiki.auth.model.enums.OrganizationStatus;
import com.pulsewiki.auth.model.enums.WorkspaceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "organizations")
public class OrganizationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "slug", nullable = false, unique = true, length = 100)
    private String slug;

    @Enumerated(EnumType.STRING)
    @Column(name = "workspace_type", nullable = false, length = 20)
    private WorkspaceType workspaceType = WorkspaceType.ORGANIZATION;

    @Column(name = "join_code", unique = true, length = 32)
    private String joinCode;

    @Column(name = "allowed_email_domain", length = 120)
    private String allowedEmailDomain;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private OrganizationStatus status = OrganizationStatus.ACTIVE;

    @Column(name = "ai_used_count", nullable = false)
    private int aiUsedCount = 0;

    @Column(name = "storage_used_mb", nullable = false)
    private int storageUsedMb = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "settings_jsonb", columnDefinition = "jsonb", nullable = false)
    private String settingsJsonb = "{\"review_cycle_days\": 90, \"pii_policy\": \"MASK_BEFORE_AI\", \"rag_min_rerank_score\": 0.45}";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public WorkspaceType getWorkspaceType() {
        return workspaceType;
    }

    public void setWorkspaceType(WorkspaceType workspaceType) {
        this.workspaceType = workspaceType;
    }

    public String getJoinCode() {
        return joinCode;
    }

    public void setJoinCode(String joinCode) {
        this.joinCode = joinCode;
    }

    public String getAllowedEmailDomain() {
        return allowedEmailDomain;
    }

    public void setAllowedEmailDomain(String allowedEmailDomain) {
        this.allowedEmailDomain = allowedEmailDomain;
    }

    public OrganizationStatus getStatus() {
        return status;
    }

    public void setStatus(OrganizationStatus status) {
        this.status = status;
    }

    public int getAiUsedCount() {
        return aiUsedCount;
    }

    public void setAiUsedCount(int aiUsedCount) {
        this.aiUsedCount = aiUsedCount;
    }

    public int getStorageUsedMb() {
        return storageUsedMb;
    }

    public void setStorageUsedMb(int storageUsedMb) {
        this.storageUsedMb = storageUsedMb;
    }

    public String getSettingsJsonb() {
        return settingsJsonb;
    }

    public void setSettingsJsonb(String settingsJsonb) {
        this.settingsJsonb = settingsJsonb;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
