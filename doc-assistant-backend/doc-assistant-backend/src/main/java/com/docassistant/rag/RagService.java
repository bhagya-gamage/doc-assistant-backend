package com.docassistant.rag;

import com.docassistant.ai.LlmClient;
import com.docassistant.config.AppProperties;
import com.docassistant.dto.Dtos.ChatRequest;
import com.docassistant.dto.Dtos.SourceDto;
import com.docassistant.entity.ChatMessage;
import com.docassistant.entity.ChatSession;
import com.docassistant.retrieval.Candidate;
import com.docassistant.retrieval.QueryRewriter;
import com.docassistant.retrieval.RetrievalService;
import com.docassistant.service.ChatService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


@Service
public class RagService {

    private static final Logger log = LoggerFactory.getLogger(RagService.class);
    private static final Pattern CITATION = Pattern.compile("\\[(\\d{1,2})]");

    private final RetrievalService retrieval;
    private final QueryRewriter rewriter;
    private final LlmClient llm;
    private final ChatService chat;
    private final PromptBuilder prompts;
    private final AppProperties props;

    public RagService(RetrievalService retrieval, QueryRewriter rewriter, LlmClient llm, ChatService chat,
                      PromptBuilder prompts, AppProperties props) {
        this.retrieval = retrieval;
        this.rewriter = rewriter;
        this.llm = llm;
        this.chat = chat;
        this.prompts = prompts;
        this.props = props;
    }

    public void streamAnswer(UUID userId, UUID workspaceId, ChatSession session, ChatRequest req, SseEmitter emitter) {
        try {
            send(emitter, "meta", Map.of("sessionId", session.getId()));

            List<ChatMessage> history = chat.recentHistory(session.getId(), props.rag().historyMessages());
            chat.saveMessage(session.getId(), "user", req.question(), null, null);

            String standalone = rewriter.rewrite(history, req.question());
            boolean rewritten = !standalone.equals(req.question());
            if (rewritten) {
                send(emitter, "rewritten", Map.of("query", standalone));
            }

            List<Candidate> hits = retrieval.retrieve(userId, workspaceId, req.documentIds(), standalone,
                    retrieval.defaultConfig());
            List<SourceDto> sources = toSources(hits);
            send(emitter, "sources", sources);

            String answer;
            if (hits.isEmpty()) {
                answer = PromptBuilder.NO_ANSWER;
                send(emitter, "token", Map.of("text", answer));
            } else {
                answer = llm.streamChat(prompts.buildAnswerMessages(history, hits, req.question()),
                        token -> send(emitter, "token", Map.of("text", token)));
            }

            ChatMessage saved = chat.saveMessage(session.getId(), "assistant", answer, sources,
                    rewritten ? standalone : null);
            send(emitter, "done", Map.of("messageId", saved.getId(), "cited", citedIndexes(answer, hits.size())));
            emitter.complete();

        } catch (ClientGoneException e) {
            log.debug("Client disconnected during streaming");
            emitter.complete();
        } catch (Exception e) {
            log.error("Streaming answer failed", e);
            try {
                send(emitter, "error", Map.of("message", "Something went wrong while generating the answer."));
            } catch (Exception ignored) {
                // client already gone
            }
            emitter.complete();
        }
    }

    public static List<SourceDto> toSources(List<Candidate> hits) {
        List<SourceDto> sources = new ArrayList<>(hits.size());
        for (int i = 0; i < hits.size(); i++) {
            Candidate h = hits.get(i);
            sources.add(new SourceDto(i + 1, h.documentId(), h.fileName(), h.page(), snippet(h.content()),
                    h.content(), Math.round(h.vectorScore() * 1000.0) / 1000.0, h.rerankScore()));
        }
        return sources;
    }

    /** Which [n] citations the answer actually uses (only valid ones), so the UI can highlight them. */
    static List<Integer> citedIndexes(String answer, int sourceCount) {
        TreeSet<Integer> cited = new TreeSet<>();
        Matcher m = CITATION.matcher(answer);
        while (m.find()) {
            int n = Integer.parseInt(m.group(1));
            if (n >= 1 && n <= sourceCount) cited.add(n);
        }
        return new ArrayList<>(cited);
    }

    private static String snippet(String content) {
        String flat = content.replaceAll("\\s+", " ").strip();
        return flat.length() > 300 ? flat.substring(0, 300) + "..." : flat;
    }

    private static void send(SseEmitter emitter, String event, Object payload) {
        try {
            emitter.send(SseEmitter.event().name(event).data(payload, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            throw new ClientGoneException(e);
        }
    }

    private static class ClientGoneException extends RuntimeException {
        ClientGoneException(Throwable cause) {
            super(cause);
        }
    }
}
