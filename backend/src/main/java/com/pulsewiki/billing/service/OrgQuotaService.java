package com.pulsewiki.billing.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.model.entity.PlanEntity;
import com.pulsewiki.billing.model.entity.SubscriptionEntity;
import com.pulsewiki.billing.model.enums.SubscriptionStatus;
import com.pulsewiki.billing.repository.PlanRepository;
import com.pulsewiki.billing.repository.SubscriptionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Service
public class OrgQuotaService {

    private static final OrgQuotaLimits FALLBACK_FREE_LIMITS =
            new OrgQuotaLimits("FREE", 5, 2, 50, 10, 50);

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final ObjectMapper objectMapper;

    public OrgQuotaService(SubscriptionRepository subscriptionRepository, PlanRepository planRepository) {
        this(subscriptionRepository, planRepository, new ObjectMapper());
    }

    @Autowired
    public OrgQuotaService(
            SubscriptionRepository subscriptionRepository,
            PlanRepository planRepository,
            ObjectMapper objectMapper
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public OrgQuotaLimits getQuotaLimits(UUID orgId) {
        SubscriptionEntity sub = subscriptionRepository
                .findTopByOrgIdAndStatusOrderByUpdatedAtDesc(orgId, SubscriptionStatus.ACTIVE)
                .orElse(null);
        if (sub == null) {
            return FALLBACK_FREE_LIMITS;
        }
        PlanEntity plan = planRepository.findById(sub.getPlanId()).orElse(null);
        if (plan == null) {
            return FALLBACK_FREE_LIMITS;
        }
        Map<String, Integer> custom = parseCustomLimits(sub.getCustomLimitsJsonb());
        int baseMembers = custom.getOrDefault("maxMembers", plan.getMaxMembers());
        int baseDepts = custom.getOrDefault("maxDepartments", plan.getMaxDepartments());
        int baseDocs = custom.getOrDefault("maxDocuments", plan.getMaxDocuments());
        int baseStorageGb = custom.getOrDefault("maxStorageGb", plan.getMaxStorageGb());
        int baseAiQuota = custom.getOrDefault("monthlyAiQuota", plan.getMonthlyAiQuota());

        return new OrgQuotaLimits(
                plan.getCode(),
                baseMembers + sub.getExtraSeats(),
                baseDepts,
                baseDocs,
                baseStorageGb + sub.getExtraStorageGb(),
                baseAiQuota + sub.getExtraAiQuota()
        );
    }

    private Map<String, Integer> parseCustomLimits(String json) {
        if (json == null || json.isBlank() || "{}".equals(json.trim())) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ignored) {
            return Map.of();
        }
    }
}
