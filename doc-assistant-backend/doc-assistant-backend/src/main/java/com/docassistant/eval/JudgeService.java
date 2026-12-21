package com.docassistant.eval;

import com.docassistant.ai.LlmClient;
import com.docassistant.retrieval.Candidate;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class JudgeService {

    public record Judgement(Double faithfulness, Double relevance) {}

    private static final Logger log = LoggerFactory.getLogger(JudgeService.class);

    private static final String INSTRUCTIONS = """
            You are a strict evaluator of a question-answering system.
            Given a question, the context excerpts that were retrieved, and the system's answer, rate two things
            as integers from 0 to 10:
            - faithfulness: 10 = every claim in the answer is supported by the context, 0 = the answer is not supported or invents facts.
            - relevance: 10 = the answer fully addresses the question, 0 = it does not address the question at all.
            Respond with JSON only: {"faithfulness": 8, "relevance": 9}""";

    private final LlmClient llm;
    private final ObjectMapper mapper;

    public JudgeService(LlmClient llm, ObjectMapper mapper) {
        this.llm = llm;
        this.mapper = mapper;
    }

    public Judgement judge(String question, String answer, List<Candidate> context) {
        try {
            StringBuilder user = new StringBuilder("Question: ").append(question).append("\n\nContext:\n");
            for (int i = 0; i < context.size(); i++) {
                String flat = context.get(i).content().replaceAll("\\s+", " ").strip();
                user.append("\n[").append(i + 1).append("] ")
                        .append(flat.length() > 800 ? flat.substring(0, 800) + "..." : flat).append("\n");
            }
            user.append("\nAnswer:\n").append(answer);

            String raw = llm.complete(null, List.of(
                    Map.of("role", "system", "content", INSTRUCTIONS),
                    Map.of("role", "user", "content", user.toString())), true);
            int start = raw.indexOf('{');
            int end = raw.lastIndexOf('}');
            JsonNode node = mapper.readTree(start >= 0 && end > start ? raw.substring(start, end + 1) : raw);
            return new Judgement(norm(node.path("faithfulness")), norm(node.path("relevance")));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Judgement(null, null);
        } catch (Exception e) {
            log.warn("Judge failed: {}", e.getMessage());
            return new Judgement(null, null);
        }
    }

    private static Double norm(JsonNode n) {
        if (!n.isNumber()) return null;
        return Math.max(0, Math.min(10, n.asDouble())) / 10.0;
    }
}
