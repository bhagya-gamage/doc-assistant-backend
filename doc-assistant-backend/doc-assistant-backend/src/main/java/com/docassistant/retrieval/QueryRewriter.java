package com.docassistant.retrieval;

import com.docassistant.ai.LlmClient;
import com.docassistant.config.AppProperties;
import com.docassistant.entity.ChatMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class QueryRewriter {

    private static final Logger log = LoggerFactory.getLogger(QueryRewriter.class);

    private static final String INSTRUCTIONS = """
            Rewrite the user's latest question as a standalone question that can be understood without the conversation.
            Resolve pronouns and references ("it", "the second one", "that policy") using the conversation.
            If the question is already standalone, return it unchanged.
            Return ONLY the rewritten question, nothing else.""";

    private final LlmClient llm;
    private final boolean enabled;

    public QueryRewriter(LlmClient llm, AppProperties props) {
        this.llm = llm;
        this.enabled = props.rag().rewriteEnabled();
    }

    public String rewrite(List<ChatMessage> history, String question) {
        if (!enabled || history.isEmpty()) return question;
        try {
            StringBuilder convo = new StringBuilder();
            for (ChatMessage m : history) {
                convo.append("user".equals(m.getRole()) ? "User: " : "Assistant: ")
                        .append(truncate(m.getContent(), 500)).append("\n");
            }
            String out = llm.complete(null, List.of(
                            Map.of("role", "system", "content", INSTRUCTIONS),
                            Map.of("role", "user", "content",
                                    "Conversation:\n" + convo + "\nLatest question: " + question + "\n\nStandalone question:")),
                    false).strip();
            if (out.length() >= 2 && out.startsWith("\"") && out.endsWith("\"")) {
                out = out.substring(1, out.length() - 1).strip();
            }
            return (out.isBlank() || out.length() > 500) ? question : out;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return question;
        } catch (Exception e) {
            log.warn("Query rewriting failed, using the original question: {}", e.getMessage());
            return question;
        }
    }

    private static String truncate(String s, int max) {
        String flat = s.replaceAll("\\s+", " ").strip();
        return flat.length() > max ? flat.substring(0, max) + "..." : flat;
    }
}
