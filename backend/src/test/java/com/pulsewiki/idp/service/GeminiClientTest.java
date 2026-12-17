package com.pulsewiki.idp.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.common.config.AiProperties;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.idp.dto.response.AiSuggestedMetadata;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Kiểm thử đơn vị cho GeminiClient (KAN-29) bằng MockRestServiceServer:
 * - Chặn tuyệt đối gửi ảnh scan nhạy cảm lên Cloud OCR (Quy tắc bất biến #3).
 * - Gọi Gemini OCR tiếng Việt, gợi ý Metadata JSON (fallback khi lỗi) và Batch Embedding 768 chiều.
 */
class GeminiClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void ocrVietnameseDocument_shouldBlockSensitiveScanBeforeAnyExternalCall() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GeminiClient client = new GeminiClient(
                new AiProperties("fake-key", "gemini-2.5-flash", "text-embedding-004", "", "", "https://api.example.test/v1beta"),
                builder.build(),
                objectMapper
        );

        byte[] sensitiveImage = new byte[]{1, 2, 3, 4};

        // Ảnh nhạy cảm tuyệt đối bị chặn cục bộ -> không có bất kỳ request nào được gửi đi
        assertThatThrownBy(() -> client.ocrVietnameseDocument(sensitiveImage, "image/png", true))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(apiEx.getErrorCode()).isEqualTo("PII_BLOCKED");
                });

        server.verify();
    }

    @Test
    void ocrVietnameseDocument_shouldSendInlineImageAndReturnExtractedMarkdown() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String geminiResponse = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          { "text": "# Biên bản Họp Giao ban\\n- Nội dung tiếng Việt rõ ràng." }
                        ]
                      }
                    }
                  ]
                }
                """;

        server.expect(requestTo("https://api.example.test/v1beta/models/gemini-2.5-flash:generateContent?key=test-key"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("inline_data")))
                .andRespond(withSuccess(geminiResponse, MediaType.APPLICATION_JSON));

        GeminiClient client = new GeminiClient(
                new AiProperties("test-key", "gemini-2.5-flash", "text-embedding-004", "", "", "https://api.example.test/v1beta"),
                builder.build(),
                objectMapper
        );

        String extracted = client.ocrVietnameseDocument(new byte[]{10, 20, 30}, "image/png", false);

        assertThat(extracted).contains("Biên bản Họp Giao ban");
        server.verify();
    }

    @Test
    void suggestMetadata_shouldParseJsonResponseAndWrapContextSafely() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String jsonInsideText = """
                {
                  "suggestedTitle": "Quy trình Hoàn ứng Công tác phí",
                  "suggestedDocType": "SOP",
                  "suggestedSecurityLevel": "PUBLIC_ORG",
                  "suggestedTags": ["hoàn-ứng", "tài-chính"],
                  "suggestedSummary": "Hướng dẫn nhân viên nộp chứng từ hoàn ứng trong 7 ngày."
                }
                """.replace("\"", "\\\"").replace("\n", "\\n");

        String geminiResponse = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"" + jsonInsideText + "\"}]}}]}";

        server.expect(requestTo("https://api.example.test/v1beta/models/gemini-2.5-flash:generateContent?key=test-key"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<document_context>")))
                .andRespond(withSuccess(geminiResponse, MediaType.APPLICATION_JSON));

        GeminiClient client = new GeminiClient(
                new AiProperties("test-key", "gemini-2.5-flash", "text-embedding-004", "", "", "https://api.example.test/v1beta"),
                builder.build(),
                objectMapper
        );

        AiSuggestedMetadata metadata = client.suggestMetadata("# Quy trình Hoàn ứng\nNộp chứng từ trong 7 ngày.");

        assertThat(metadata.suggestedTitle()).isEqualTo("Quy trình Hoàn ứng Công tác phí");
        assertThat(metadata.suggestedDocType()).isEqualTo(DocType.SOP);
        assertThat(metadata.suggestedSecurityLevel()).isEqualTo(SecurityLevel.PUBLIC_ORG);
        assertThat(metadata.suggestedTags()).containsExactly("hoàn-ứng", "tài-chính");
        assertThat(metadata.aiFallback()).isFalse();
        server.verify();
    }

    @Test
    void suggestMetadata_shouldFallbackGracefullyWhenGeminiUnavailable() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo("https://api.example.test/v1beta/models/gemini-2.5-flash:generateContent?key=test-key"))
                .andRespond(withServerError());

        GeminiClient client = new GeminiClient(
                new AiProperties("test-key", "gemini-2.5-flash", "text-embedding-004", "", "", "https://api.example.test/v1beta"),
                builder.build(),
                objectMapper
        );

        AiSuggestedMetadata fallback = client.suggestMetadata("# Sổ tay Văn hóa Công ty\nNội dung hướng dẫn.");

        assertThat(fallback.aiFallback()).isTrue();
        assertThat(fallback.suggestedTitle()).isEqualTo("Sổ tay Văn hóa Công ty");
        assertThat(fallback.suggestedDocType()).isEqualTo(DocType.OTHER);
        server.verify();
    }

    @Test
    void embedBatch_shouldReturn768DimVectorsAndThrow503WhenKeyMissing() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        StringBuilder vec768 = new StringBuilder("[");
        for (int i = 0; i < 768; i++) {
            if (i > 0) vec768.append(',');
            vec768.append("0.01");
        }
        vec768.append(']');

        String embedResponse = "{\"embeddings\":[{\"values\":" + vec768 + "},{\"values\":" + vec768 + "}]}";

        server.expect(requestTo("https://api.example.test/v1beta/models/text-embedding-004:batchEmbedContents?key=test-key"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("RETRIEVAL_DOCUMENT")))
                .andRespond(withSuccess(embedResponse, MediaType.APPLICATION_JSON));

        GeminiClient client = new GeminiClient(
                new AiProperties("test-key", "gemini-2.5-flash", "text-embedding-004", "", "", "https://api.example.test/v1beta"),
                builder.build(),
                objectMapper
        );

        List<float[]> vectors = client.embedBatch(List.of("Đoạn 1", "Đoạn 2"));

        assertThat(vectors).hasSize(2);
        assertThat(vectors.get(0)).hasSize(768);
        assertThat(vectors.get(1)).hasSize(768);
        server.verify();

        // Khi chưa cấu hình API key -> trả 503 AI_SERVICE_UNAVAILABLE (để TX2 chuyển index_status=FAILED)
        GeminiClient noKeyClient = new GeminiClient(
                new AiProperties("", "gemini-2.5-flash", "text-embedding-004", "", "", "https://api.example.test/v1beta"),
                RestClient.builder().build(),
                objectMapper
        );
        assertThatThrownBy(() -> noKeyClient.embedBatch(List.of("Đoạn 1")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AI_SERVICE_UNAVAILABLE");
                });
    }
}
