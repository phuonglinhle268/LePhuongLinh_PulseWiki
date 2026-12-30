package com.pulsewiki.auth.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.UpdateOrgSettingsRequest;
import com.pulsewiki.auth.dto.response.OrgSettingsResponse;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class OrgSettingsService {

    private static final int DEFAULT_REVIEW_CYCLE_DAYS = 90;
    private static final PiiPolicy DEFAULT_PII_POLICY = PiiPolicy.MASK_BEFORE_AI;
    private static final double DEFAULT_RAG_MIN_RERANK_SCORE = 0.45;
    private static final String JOIN_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final SecureRandom secureRandom = new SecureRandom();

    private final OrganizationRepository organizationRepository;
    private final ObjectMapper objectMapper;
    private final AuditEventService auditEventService;

    public OrgSettingsService(
            OrganizationRepository organizationRepository,
            ObjectMapper objectMapper,
            AuditEventService auditEventService
    ) {
        this.organizationRepository = organizationRepository;
        this.objectMapper = objectMapper;
        this.auditEventService = auditEventService;
    }

    @Transactional(readOnly = true)
    public OrgSettingsResponse getSettings(UserPrincipal principal) {
        UUID orgId = requireOrgId(principal);
        OrganizationEntity org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy không gian công ty."
                ));
        return toResponse(org);
    }

    @Transactional
    public OrgSettingsResponse updateSettings(UserPrincipal principal, UpdateOrgSettingsRequest request) {
        UUID orgId = requireOrgId(principal);
        OrganizationEntity org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy không gian công ty."
                ));

        Map<String, Object> settingsMap = new LinkedHashMap<>();
        settingsMap.put("review_cycle_days", request.reviewCycleDays());
        settingsMap.put("pii_policy", request.piiPolicy().name());
        settingsMap.put("rag_min_rerank_score", request.ragMinRerankScore());

        try {
            org.setSettingsJsonb(objectMapper.writeValueAsString(settingsMap));
        } catch (JsonProcessingException ex) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "INTERNAL_SERVER_ERROR",
                    "Không thể lưu cấu hình chính sách công ty."
            );
        }

        if (request.allowedEmailDomain() != null) {
            String trimmed = request.allowedEmailDomain().trim().toLowerCase(Locale.ROOT);
            org.setAllowedEmailDomain(trimmed.isEmpty() ? null : trimmed);
        }

        org = organizationRepository.save(org);

        auditEventService.record(
                orgId,
                principal.userId(),
                "UPDATE_ORG_SETTINGS",
                "ORGANIZATION",
                orgId,
                Map.of(
                        "reviewCycleDays", request.reviewCycleDays(),
                        "piiPolicy", request.piiPolicy().name(),
                        "ragMinRerankScore", request.ragMinRerankScore()
                )
        );

        return toResponse(org);
    }

    /**
     * Tạo lại mã mời công ty (join_code) mới ngẫu nhiên để vô hiệu hóa mã mời cũ (KAN-167).
     */
    @Transactional
    public OrgSettingsResponse rotateJoinCode(UserPrincipal principal) {
        UUID orgId = requireOrgId(principal);
        OrganizationEntity org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy không gian công ty."
                ));

        String newCode;
        do {
            StringBuilder sb = new StringBuilder(8);
            for (int i = 0; i < 8; i++) {
                sb.append(JOIN_CODE_ALPHABET.charAt(secureRandom.nextInt(JOIN_CODE_ALPHABET.length())));
            }
            newCode = sb.toString();
        } while (organizationRepository.existsByJoinCode(newCode));

        org.setJoinCode(newCode);
        org = organizationRepository.save(org);

        auditEventService.record(
                orgId,
                principal.userId(),
                "ROTATE_JOIN_CODE",
                "ORGANIZATION",
                orgId,
                Map.of("rotated", true)
        );

        return toResponse(org);
    }

    private OrgSettingsResponse toResponse(OrganizationEntity org) {
        int reviewCycleDays = DEFAULT_REVIEW_CYCLE_DAYS;
        PiiPolicy piiPolicy = DEFAULT_PII_POLICY;
        double ragMinRerankScore = DEFAULT_RAG_MIN_RERANK_SCORE;

        if (org.getSettingsJsonb() != null && !org.getSettingsJsonb().isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(org.getSettingsJsonb());
                if (root.has("review_cycle_days") && root.get("review_cycle_days").isInt()) {
                    reviewCycleDays = root.get("review_cycle_days").asInt();
                }
                if (root.has("pii_policy") && root.get("pii_policy").isTextual()) {
                    piiPolicy = PiiPolicy.valueOf(root.get("pii_policy").asText());
                }
                if (root.has("rag_min_rerank_score") && root.get("rag_min_rerank_score").isNumber()) {
                    ragMinRerankScore = root.get("rag_min_rerank_score").asDouble();
                }
            } catch (Exception ignored) {
                // Keep safe defaults if legacy JSON is malformed
            }
        }

        return new OrgSettingsResponse(
                org.getId(),
                org.getName(),
                org.getSlug(),
                org.getJoinCode(),
                org.getAllowedEmailDomain(),
                reviewCycleDays,
                piiPolicy,
                ragMinRerankScore
        );
    }

    private UUID requireOrgId(UserPrincipal principal) {
        if (principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Tài khoản quản trị nền tảng không được thao tác cấu hình nội bộ công ty."
            );
        }
        return principal.orgId();
    }
}
