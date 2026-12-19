package com.pulsewiki.rag.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.common.config.AiProperties;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.rag.dto.response.HybridSearchCandidate;
import com.pulsewiki.rag.dto.response.RerankedCandidate;
import com.pulsewiki.rag.dto.response.RrfCandidate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Client tích hợp Cohere Rerank Multilingual ({@code rerank-multilingual-v3.0}) để chấm điểm liên quan chính xác
 * và lọc ngưỡng tin cậy {@code >= 0.45} trước khi đưa ngữ cảnh vào LLM (KAN-35, UC-12).
 */
@Service
public class RerankClient {

    private static final Logger log = LoggerFactory.getLogger(RerankClient.class);

    public static final double DEFAULT_MIN_THRESHOLD = 0.45d;
    public static final int DEFAULT_TOP_N = 5;
    private static final String DEFAULT_COHERE_BASE_URL = "https://api.cohere.com/v2";

    private final AiProperties aiProperties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String cohereBaseUrl;

    @Autowired
    public RerankClient(AiProperties aiProperties, ObjectMapper objectMapper) {
        this(aiProperties, buildDefaultRestClient(), objectMapper, DEFAULT_COHERE_BASE_URL);
    }

    public RerankClient(
            AiProperties aiProperties,
            RestClient restClient,
            ObjectMapper objectMapper,
            String cohereBaseUrl
    ) {
        this.aiProperties = aiProperties;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.cohereBaseUrl = (cohereBaseUrl == null || cohereBaseUrl.isBlank())
                ? DEFAULT_COHERE_BASE_URL
                : cohereBaseUrl.replaceAll("/+$", "");
    }

    private static RestClient buildDefaultRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(15));
        return RestClient.builder().requestFactory(factory).build();
    }

    /**
     * Chấm điểm lại danh sách ứng viên RRF bằng ngưỡng mặc định {@code 0.45} và lấy tối đa {@code 5} đoạn.
     */
    public List<RerankedCandidate> rerank(String query, List<RrfCandidate> candidates) {
        return rerank(query, candidates, DEFAULT_MIN_THRESHOLD, DEFAULT_TOP_N);
    }

    /**
     * Gọi Cohere Rerank API, lọc các đoạn có {@code relevance_score >= minThreshold} và giữ tối đa {@code topN}.
     * Ném {@code 503 AI_SERVICE_UNAVAILABLE} khi thiếu {@code COHERE_API_KEY} hoặc API lỗi để tầng Service fallback FTS.
     */
    public List<RerankedCandidate> rerank(
            String query,
            List<RrfCandidate> candidates,
            double minThreshold,
            int topN
    ) {
        if (query == null || query.isBlank() || candidates == null || candidates.isEmpty() || topN <= 0) {
            return List.of();
        }
        String apiKey = aiProperties.cohereApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "AI_SERVICE_UNAVAILABLE",
                    "Chưa cấu hình COHERE_API_KEY cho dịch vụ Rerank."
            );
        }

        List<String> documents = candidates.stream()
                .map(rrf -> formatDocumentText(rrf.candidate()))
                .toList();

        Map<String, Object> body = Map.of(
                "model", aiProperties.resolvedCohereRerankModel(),
                "query", query.trim(),
                "documents", documents,
                "top_n", Math.min(topN, candidates.size())
        );

        try {
            String raw = restClient.post()
                    .uri(cohereBaseUrl + "/rerank")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey.trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(raw);
            JsonNode results = root.path("results");
            if (!results.isArray()) {
                throw new IllegalStateException("Phản hồi Cohere Rerank thiếu mảng results.");
            }

            List<RerankedCandidate> filtered = new ArrayList<>();
            for (JsonNode item : results) {
                int index = item.path("index").asInt(-1);
                double score = item.path("relevance_score").asDouble(0.0d);
                if (index >= 0 && index < candidates.size() && score >= minThreshold) {
                    filtered.add(new RerankedCandidate(candidates.get(index), score));
                }
            }

            return filtered.stream()
                    .sorted(Comparator.comparingDouble(RerankedCandidate::rerankScore).reversed())
                    .limit(topN)
                    .toList();
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Gọi Cohere Rerank API thất bại ({}), chuyển sang fallback nếu khả dụng.", ex.getClass().getSimpleName());
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "AI_SERVICE_UNAVAILABLE",
                    "Dịch vụ Cohere Rerank tạm thời gián đoạn."
            );
        }
    }

    private static String formatDocumentText(HybridSearchCandidate c) {
        if (c.sectionTitle() == null || c.sectionTitle().isBlank()) {
            return c.content();
        }
        return c.sectionTitle().trim() + "\n" + c.content();
    }
}
