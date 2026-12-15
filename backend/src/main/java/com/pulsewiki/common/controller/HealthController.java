package com.pulsewiki.common.controller;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final ObjectProvider<JdbcTemplate> jdbcTemplateProvider;

    public HealthController(ObjectProvider<JdbcTemplate> jdbcTemplateProvider) {
        this.jdbcTemplateProvider = jdbcTemplateProvider;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("service", "pulsewiki-backend");
        body.put("status", "UP");
        body.put("timestamp", Instant.now().toString());

        JdbcTemplate jdbc = jdbcTemplateProvider.getIfAvailable();
        if (jdbc != null) {
            try {
                Integer one = jdbc.queryForObject("SELECT 1", Integer.class);
                Boolean hasVector = jdbc.queryForObject(
                        "SELECT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'vector')",
                        Boolean.class
                );
                body.put("database", one != null && one == 1 ? "UP" : "UNKNOWN");
                body.put("pgvector", Boolean.TRUE.equals(hasVector));
            } catch (Exception ex) {
                body.put("database", "DOWN");
                body.put("pgvector", false);
            }
        } else {
            body.put("database", "NOT_CONFIGURED");
            body.put("pgvector", false);
        }
        return ResponseEntity.ok(body);
    }
}
