package com.pulsewiki.rag.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.common.config.AiProperties;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.rag.dto.response.HybridSearchCandidate;
import com.pulsewiki.rag.dto.response.RerankedCandidate;
import com.pulsewiki.rag.dto.response.RrfCandidate;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Unit test cho {@link RerankClient} (KAN-35) bằng {@link MockRestServiceServer}:
 * xác minh gọi Cohere Rerank, lọc ngưỡng tin cậy {@code >= 0.45}, giới hạn {@code topN = 5},
 * và ném {@code 503 AI_SERVICE_UNAVAILABLE} khi thiếu key hoặc API lỗi (để {@code RagService} fallback FTS).
 */
class RerankClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void rerank_shouldFilterByMinThresholdAndSortDescending() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String cohereResponse = """
                {
                  "results": [
                    { "index": 1, "relevance_score": 0.91 },
                    { "index": 0, "relevance_score": 0.52 },
                    { "index": 2, "relevance_score": 0.44 }
                  ]
                }
                """;

        server.expect(requestTo("https://api.cohere.test/v2/rerank"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-cohere-key"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("rerank-multilingual-v3.0")))
                .andRespond(withSuccess(cohereResponse, MediaType.APPLICATION_JSON));

        RerankClient client = new RerankClient(
                new AiProperties("", "", "", "test-cohere-key", "rerank-multilingual-v3.0", ""),
                builder.build(),
                objectMapper,
                "https://api.cohere.test/v2"
        );

        RrfCandidate c0 = rrfCandidate("Đoạn 0", 0.02);
        RrfCandidate c1 = rrfCandidate("Đoạn 1", 0.03);
        RrfCandidate c2 = rrfCandidate("Đoạn 2", 0.01);

        List<RerankedCandidate> reranked = client.rerank("nghỉ phép năm", List.of(c0, c1, c2), 0.45d, 5);

        assertThat(reranked).hasSize(2);
        assertThat(reranked.get(0).rrfCandidate()).isEqualTo(c1);
        assertThat(reranked.get(0).rerankScore()).isEqualTo(0.91d);
        assertThat(reranked.get(1).rrfCandidate()).isEqualTo(c0);
        assertThat(reranked.get(1).rerankScore()).isEqualTo(0.52d);
        server.verify();
    }

    @Test
    void rerank_shouldThrowServiceUnavailableWhenKeyMissingOrApiFails() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        RerankClient missingKeyClient = new RerankClient(
                new AiProperties("", "", "", "", "rerank-multilingual-v3.0", ""),
                builder.build(),
                objectMapper,
                "https://api.cohere.test/v2"
        );

        List<RrfCandidate> candidates = List.of(rrfCandidate("Đoạn 0", 0.03));

        assertThatThrownBy(() -> missingKeyClient.rerank("nghỉ phép", candidates))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AI_SERVICE_UNAVAILABLE");
                });

        server.expect(requestTo("https://api.cohere.test/v2/rerank"))
                .andRespond(withServerError());

        RerankClient failingClient = new RerankClient(
                new AiProperties("", "", "", "test-cohere-key", "rerank-multilingual-v3.0", ""),
                builder.build(),
                objectMapper,
                "https://api.cohere.test/v2"
        );

        assertThatThrownBy(() -> failingClient.rerank("nghỉ phép", candidates))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AI_SERVICE_UNAVAILABLE");
                });

        server.verify();
    }

    @Test
    void rerank_shouldReturnEmptyWhenCandidatesEmptyOrQueryBlank() {
        RerankClient client = new RerankClient(
                new AiProperties("", "", "", "test-cohere-key", "rerank-multilingual-v3.0", ""),
                RestClient.builder().build(),
                objectMapper,
                "https://api.cohere.test/v2"
        );

        assertThat(client.rerank("nghỉ phép", List.of())).isEmpty();
        assertThat(client.rerank("  ", List.of(rrfCandidate("Đoạn 0", 0.03)))).isEmpty();
    }

    private static RrfCandidate rrfCandidate(String content, double rrfScore) {
        HybridSearchCandidate candidate = new HybridSearchCandidate(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                0, 1, "Mục 1", content, "Tài liệu",
                DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                "v1.0", 0.8d, 1
        );
        return new RrfCandidate(candidate, rrfScore, 1, 1);
    }
}
