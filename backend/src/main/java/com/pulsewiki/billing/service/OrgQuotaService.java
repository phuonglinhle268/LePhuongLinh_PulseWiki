package com.pulsewiki.billing.service;

import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.model.entity.PlanEntity;
import com.pulsewiki.billing.model.entity.SubscriptionEntity;
import com.pulsewiki.billing.model.enums.SubscriptionStatus;
import com.pulsewiki.billing.repository.PlanRepository;
import com.pulsewiki.billing.repository.SubscriptionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class OrgQuotaService {

    private static final OrgQuotaLimits FALLBACK_FREE_LIMITS =
            new OrgQuotaLimits("FREE", 5, 2, 50, 10, 50);

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;

    public OrgQuotaService(SubscriptionRepository subscriptionRepository, PlanRepository planRepository) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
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
        return new OrgQuotaLimits(
                plan.getCode(),
                plan.getMaxMembers() + sub.getExtraSeats(),
                plan.getMaxDepartments(),
                plan.getMaxDocuments(),
                plan.getMaxStorageGb() + sub.getExtraStorageGb(),
                plan.getMonthlyAiQuota() + sub.getExtraAiQuota()
        );
    }
}
