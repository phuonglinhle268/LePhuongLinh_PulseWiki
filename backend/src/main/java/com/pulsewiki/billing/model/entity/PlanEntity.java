package com.pulsewiki.billing.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "plans")
public class PlanEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "code", nullable = false, unique = true, length = 32)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "monthly_price", nullable = false)
    private int monthlyPrice;

    @Column(name = "yearly_price", nullable = false)
    private int yearlyPrice;

    @Column(name = "max_members", nullable = false)
    private int maxMembers;

    @Column(name = "max_departments", nullable = false)
    private int maxDepartments;

    @Column(name = "max_documents", nullable = false)
    private int maxDocuments;

    @Column(name = "max_storage_gb", nullable = false)
    private int maxStorageGb;

    @Column(name = "monthly_ai_quota", nullable = false)
    private int monthlyAiQuota;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "features_jsonb", columnDefinition = "jsonb", nullable = false)
    private String featuresJsonb = "{}";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getMonthlyPrice() {
        return monthlyPrice;
    }

    public void setMonthlyPrice(int monthlyPrice) {
        this.monthlyPrice = monthlyPrice;
    }

    public int getYearlyPrice() {
        return yearlyPrice;
    }

    public void setYearlyPrice(int yearlyPrice) {
        this.yearlyPrice = yearlyPrice;
    }

    public int getMaxMembers() {
        return maxMembers;
    }

    public void setMaxMembers(int maxMembers) {
        this.maxMembers = maxMembers;
    }

    public int getMaxDepartments() {
        return maxDepartments;
    }

    public void setMaxDepartments(int maxDepartments) {
        this.maxDepartments = maxDepartments;
    }

    public int getMaxDocuments() {
        return maxDocuments;
    }

    public void setMaxDocuments(int maxDocuments) {
        this.maxDocuments = maxDocuments;
    }

    public int getMaxStorageGb() {
        return maxStorageGb;
    }

    public void setMaxStorageGb(int maxStorageGb) {
        this.maxStorageGb = maxStorageGb;
    }

    public int getMonthlyAiQuota() {
        return monthlyAiQuota;
    }

    public void setMonthlyAiQuota(int monthlyAiQuota) {
        this.monthlyAiQuota = monthlyAiQuota;
    }

    public String getFeaturesJsonb() {
        return featuresJsonb;
    }

    public void setFeaturesJsonb(String featuresJsonb) {
        this.featuresJsonb = featuresJsonb;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
