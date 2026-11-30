package com.quachduchuy.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Gọi Google Gemini API (REST) để sinh văn bản.
 * Tài liệu: https://ai.google.dev/api/generate-content
 */
@Slf4j
@Service
public class GeminiService {

    private final ObjectMapper objectMapper = new ObjectMapper();
    /** Dùng cho bài viết dài (lịch trình). */
    private final RestClient restClient = createClient(Duration.ofSeconds(60));
    /** Dùng khi người dùng đang đợi trang tải (hiểu câu tìm kiếm). */
    private final RestClient quickClient = createClient(Duration.ofSeconds(15));

    @Value("${gemini.api-key}")
    private String apiKey;

    @Value("${gemini.model}")
    private String model;

    @Value("${gemini.url}")
    private String baseUrl;

    /** Đặt thời gian chờ để trang không treo khi Gemini phản hồi chậm. */
    private static RestClient createClient(Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().requestFactory(factory).build();
    }

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank() && !apiKey.startsWith("YOUR_");
    }

    /**
     * Gửi câu lệnh (prompt) cho Gemini và nhận câu trả lời.
     * Trả về Optional.empty() nếu chưa có API key hoặc gọi lỗi, để nơi gọi dùng phương án dự phòng.
     */
    public Optional<String> generate(String prompt) {
        return call(restClient, prompt, Map.of("temperature", 0.7, "maxOutputTokens", 8192));
    }

    /** Yêu cầu Gemini trả về JSON. Nội dung vẫn phải được kiểm tra lại trước khi dùng. */
    public Optional<JsonNode> generateJson(String prompt) {
        Map<String, Object> config = Map.of(
                "temperature", 0, "maxOutputTokens", 2048, "responseMimeType", "application/json");
        return call(quickClient, prompt, config).flatMap(this::parseJson);
    }

    private Optional<JsonNode> parseJson(String text) {
        // Phòng trường hợp model vẫn bọc JSON trong khối ```json ... ```
        String json = text.strip().replaceAll("^```(?:json)?\\s*|\\s*```$", "");
        try {
            JsonNode node = objectMapper.readTree(json);
            return node != null && node.isObject() ? Optional.of(node) : Optional.empty();
        } catch (Exception e) {
            log.warn("Gemini trả về JSON không hợp lệ");
            return Optional.empty();
        }
    }

    private Optional<String> call(RestClient client, String prompt, Map<String, Object> generationConfig) {
        if (!isConfigured()) {
            return Optional.empty();
        }

        // Cấu trúc body theo đúng định dạng Gemini yêu cầu
        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", generationConfig
        );

        try {
            JsonNode response = client.post()
                    .uri(baseUrl + model + ":generateContent")
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            // Câu trả lời nằm ở candidates[0].content.parts[*].text (bỏ phần "suy nghĩ" của model)
            StringBuilder answer = new StringBuilder();
            for (JsonNode part : response.path("candidates").path(0).path("content").path("parts")) {
                if (!part.path("thought").asBoolean(false)) {
                    answer.append(part.path("text").asText(""));
                }
            }
            String text = answer.toString();
            return text.isBlank() ? Optional.empty() : Optional.of(text);
        } catch (Exception e) {
            log.error("Gọi Gemini thất bại: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
