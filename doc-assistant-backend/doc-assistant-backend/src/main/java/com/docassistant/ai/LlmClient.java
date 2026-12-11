package com.docassistant.ai;

import com.docassistant.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
public class LlmClient {

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final ObjectMapper mapper;
    private final String baseUrl;
    private final String apiKey;
    private final String chatModel;
    private final boolean jsonMode;

    public LlmClient(AppProperties props, ObjectMapper mapper) {
        this.mapper = mapper;
        this.baseUrl = props.ai().baseUrl().replaceAll("/+$", "");
        this.apiKey = props.ai().apiKey();
        this.chatModel = props.ai().chatModel();
        this.jsonMode = props.ai().jsonMode();
    }

    public String streamChat(List<Map<String, String>> messages, Consumer<String> onToken)
            throws IOException, InterruptedException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", chatModel);
        body.put("messages", messages);
        body.put("stream", true);

        HttpResponse<Stream<String>> response = http.send(request(body), HttpResponse.BodyHandlers.ofLines());
        if (response.statusCode() >= 400) {
            String err = response.body().collect(Collectors.joining("\n"));
            throw new IOException("LLM API error " + response.statusCode() + ": " + shorten(err));
        }

        StringBuilder full = new StringBuilder();
        try (Stream<String> lines = response.body()) {
            Iterator<String> it = lines.iterator();
            while (it.hasNext()) {
                String line = it.next();
                if (!line.startsWith("data:")) continue;
                String data = line.substring(5).strip();
                if (data.isEmpty()) continue;
                if (data.equals("[DONE]")) break;
                JsonNode delta = mapper.readTree(data).path("choices").path(0).path("delta").path("content");
                if (delta.isTextual() && !delta.asText().isEmpty()) {
                    String token = delta.asText();
                    full.append(token);
                    onToken.accept(token);
                }
            }
        }
        return full.toString();
    }

    public String complete(String modelOverride, List<Map<String, String>> messages, boolean json)
            throws IOException, InterruptedException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", modelOverride == null || modelOverride.isBlank() ? chatModel : modelOverride);
        body.put("messages", messages);
        body.put("stream", false);
        if (json && jsonMode) {
            body.put("response_format", Map.of("type", "json_object"));
        }

        HttpResponse<String> response = http.send(request(body), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new IOException("LLM API error " + response.statusCode() + ": " + shorten(response.body()));
        }
        return mapper.readTree(response.body()).path("choices").path(0).path("message").path("content").asText("");
    }

    private HttpRequest request(Map<String, Object> body) throws IOException {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("AI_API_KEY is not configured");
        }
        return HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofMinutes(3))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                .build();
    }

    private static String shorten(String s) {
        return s.length() > 500 ? s.substring(0, 500) : s;
    }
}
