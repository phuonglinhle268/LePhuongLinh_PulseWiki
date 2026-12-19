package com.pulsewiki.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cấu hình tích hợp dịch vụ AI (Gemini Chat/OCR, Gemini Embedding & Cohere Rerank) từ biến môi trường.
 */
@ConfigurationProperties(prefix = "pulsewiki.ai")
public record AiProperties(
        String geminiApiKey,
        String geminiChatModel,
        String geminiEmbeddingModel,
        String cohereApiKey,
        String cohereRerankModel,
        String geminiBaseUrl
) {
    /** Trả về Base URL chuẩn của Gemini Generative Language API nếu chưa cấu hình riêng. */
    public String resolvedGeminiBaseUrl() {
        return (geminiBaseUrl == null || geminiBaseUrl.isBlank())
                ? "https://generativelanguage.googleapis.com/v1beta"
                : geminiBaseUrl.replaceAll("/+$", "");
    }

    /** Trả về tên model Chat/OCR mặc định nếu chưa cấu hình. */
    public String resolvedChatModel() {
        return (geminiChatModel == null || geminiChatModel.isBlank())
                ? "gemini-3.5-flash-lite"
                : geminiChatModel.trim();
    }

    /** Trả về tên model Embedding mặc định nếu chưa cấu hình. */
    public String resolvedEmbeddingModel() {
        return (geminiEmbeddingModel == null || geminiEmbeddingModel.isBlank())
                ? "gemini-embedding-001"
                : geminiEmbeddingModel.trim();
    }

    /** Trả về tên model Cohere Rerank mặc định nếu chưa cấu hình. */
    public String resolvedCohereRerankModel() {
        return (cohereRerankModel == null || cohereRerankModel.isBlank())
                ? "rerank-multilingual-v3.0"
                : cohereRerankModel.trim();
    }
}
