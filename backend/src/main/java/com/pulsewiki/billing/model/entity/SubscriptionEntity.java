package com.pulsewiki.billing.model.entity;

import com.pulsewiki.billing.model.enums.BillingCycle;
import com.pulsewiki.billing.model.enums.SubscriptionStatus;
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
@Table(name = "subscriptions")
public class SubscriptionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "org_id", nullable = false)
    private UUID orgId;

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_cycle", nullable = false, length = 16)
    private BillingCycle billingCycle = BillingCycle.MONTHLY;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SubscriptionStatus status = SubscriptionStatus.ACTIVE;

    @Column(name = "extra_seats", nullable = false)
    private int extraSeats = 0;

    @Column(name = "extra_ai_quota", nullable = false)
    private int extraAiQuota = 0;

    @Column(name = "extra_storage_gb", nullable = false)
    private int extraStorageGb = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "custom_limits_jsonb", columnDefinition = "jsonb", nullable = false)
    private String customLimitsJsonb = "{}";

    @Column(name = "current_period_start", nullable = false)
    private Instant currentPeriodStart;

    @Column(name = "current_period_end", nullable = false)
    private Instant currentPeriodEnd;

    @Column(name = "grace_until")
    private Instant graceUntil;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getOrgId() {
        return orgId;
    }

    public void setOrgId(UUID orgId) {
        this.orgId = orgId;
    }

    public UUID getPlanId() {
        return planId;
    }

    public void setPlanId(UUID planId) {
        this.planId = planId;
    }

    public BillingCycle getBillingCycle() {
        return billingCycle;
    }

    public void setBillingCycle(BillingCycle billingCycle) {
        this.billingCycle = billingCycle;
    }

    public SubscriptionStatus getStatus() {
        return status;
    }

    public void setStatus(SubscriptionStatus status) {
        this.status = status;
    }

    public int getExtraSeats() {
        return extraSeats;
    }

    public void setExtraSeats(int extraSeats) {
        this.extraSeats = extraSeats;
    }

    public int getExtraAiQuota() {
        return extraAiQuota;
    }

    public void setExtraAiQuota(int extraAiQuota) {
        this.extraAiQuota = extraAiQuota;
    }

    public int getExtraStorageGb() {
        return extraStorageGb;
    }

    public void setExtraStorageGb(int extraStorageGb) {
        this.extraStorageGb = extraStorageGb;
    }

    public String getCustomLimitsJsonb() {
        return customLimitsJsonb;
    }

    public void setCustomLimitsJsonb(String customLimitsJsonb) {
        this.customLimitsJsonb = customLimitsJsonb;
    }

    public Instant getCurrentPeriodStart() {
        return currentPeriodStart;
    }

    public void setCurrentPeriodStart(Instant currentPeriodStart) {
        this.currentPeriodStart = currentPeriodStart;
    }

    public Instant getCurrentPeriodEnd() {
        return currentPeriodEnd;
    }

    public void setCurrentPeriodEnd(Instant currentPeriodEnd) {
        this.currentPeriodEnd = currentPeriodEnd;
    }

    public Instant getGraceUntil() {
        return graceUntil;
    }

    public void setGraceUntil(Instant graceUntil) {
        this.graceUntil = graceUntil;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
