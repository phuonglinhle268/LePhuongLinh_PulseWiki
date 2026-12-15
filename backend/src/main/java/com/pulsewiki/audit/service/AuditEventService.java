package com.pulsewiki.audit.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;

/**
 * Append-only audit log writer (M7). Callers MUST never pass passwords, JWTs, or raw PII in metadata.
 */
@Service
public class AuditEventService {

    private static final Logger log = LoggerFactory.getLogger(AuditEventService.class);

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AuditEventService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public void record(
            UUID orgId,
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            Map<String, Object> metadata
    ) {
        String metadataJson = toJson(metadata == null ? Collections.emptyMap() : metadata);
        jdbcTemplate.update(
                "INSERT INTO audit_logs (org_id, actor_id, action, target_type, target_id, metadata_jsonb) " +
                        "VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb))",
                orgId,
                actorId,
                action,
                targetType,
                targetId,
                metadataJson
        );
    }

    private String toJson(Map<String, Object> metadata) {
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize audit metadata, storing empty JSON object");
            return "{}";
        }
    }
}
