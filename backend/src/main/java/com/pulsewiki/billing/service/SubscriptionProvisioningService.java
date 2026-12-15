package com.pulsewiki.billing.service;

import com.pulsewiki.billing.model.entity.PlanEntity;
import com.pulsewiki.billing.model.entity.SubscriptionEntity;
import com.pulsewiki.billing.model.enums.BillingCycle;
import com.pulsewiki.billing.model.enums.SubscriptionStatus;
import com.pulsewiki.billing.repository.PlanRepository;
import com.pulsewiki.billing.repository.SubscriptionRepository;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
public class SubscriptionProvisioningService {

    public static final String FREE_PLAN_CODE = "FREE";

    private final PlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final Clock clock;

    public SubscriptionProvisioningService(
            PlanRepository planRepository,
            SubscriptionRepository subscriptionRepository,
            Clock clock
    ) {
        this.planRepository = planRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.clock = clock;
    }

    public String provisionFreePlan(UUID orgId) {
        PlanEntity freePlan = planRepository.findByCode(FREE_PLAN_CODE)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "INTERNAL_SERVER_ERROR",
                        "Không tìm thấy cấu hình gói FREE mặc định."
                ));

        Instant now = clock.instant();
        SubscriptionEntity subscription = new SubscriptionEntity();
        subscription.setOrgId(orgId);
        subscription.setPlanId(freePlan.getId());
        subscription.setBillingCycle(BillingCycle.MONTHLY);
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setCurrentPeriodStart(now);
        subscription.setCurrentPeriodEnd(now.plus(30, ChronoUnit.DAYS));
        subscription.setUpdatedAt(now);
        subscriptionRepository.save(subscription);

        return freePlan.getCode();
    }
}
