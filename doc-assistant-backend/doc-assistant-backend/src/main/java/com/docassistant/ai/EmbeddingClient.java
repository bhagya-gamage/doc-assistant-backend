package com.docassistant.ai;

import com.docassistant.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

@Component
public class EmbeddingClient {

    private final RestClient client;
    private final String model;
    private final int batchSize;
    private final String apiKey;

    public EmbeddingClient(AppProperties props, RestClient.Builder builder) {
        this.apiKey = props.ai().apiKey();
        this.model = props.ai().embeddingModel();
        this.batchSize = Math.max(1, props.ai().embeddingBatchSize());
        this.client = builder.baseUrl(props.ai().baseUrl()).build();
    }

    public List<float[]> embed(List<String> inputs) {
        return embed(inputs, done -> {});
    }

    /** onProgress receives the number of inputs embedded so far, after every batch. */
    public List<float[]> embed(List<String> inputs, IntConsumer onProgress) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("AI_API_KEY is not configured");
        }
        List<float[]> result = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i += batchSize) {
            List<String> batch = inputs.subList(i, Math.min(i + batchSize, inputs.size()));
            JsonNode response = client.post()
                    .uri("/embeddings")
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", model, "input", batch))
                    .retrieve()
                    .body(JsonNode.class);

            float[][] ordered = new float[batch.size()][];
            for (JsonNode item : response.get("data")) {
                JsonNode e = item.get("embedding");
                float[] v = new float[e.size()];
                for (int j = 0; j < v.length; j++) v[j] = (float) e.get(j).asDouble();
                ordered[item.get("index").asInt()] = v;
            }
            for (float[] v : ordered) result.add(v);
            onProgress.accept(result.size());
        }
        return result;
    }

    public float[] embedOne(String text) {
        return embed(List.of(text)).get(0);
    }
}
