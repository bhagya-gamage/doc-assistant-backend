package com.docassistant.retrieval;

import com.docassistant.ai.EmbeddingClient;
import com.docassistant.config.AppProperties;
import com.docassistant.config.SearchMode;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;


@Service
public class RetrievalService {

    static final int RRF_K = 60;

    public record Config(String name, SearchMode mode, boolean rerank, int topK) {}

    private final VectorStoreService vectors;
    private final EmbeddingClient embeddings;
    private final RerankService reranker;
    private final AppProperties props;

    public RetrievalService(VectorStoreService vectors, EmbeddingClient embeddings,
                            RerankService reranker, AppProperties props) {
        this.vectors = vectors;
        this.embeddings = embeddings;
        this.reranker = reranker;
        this.props = props;
    }

    public Config defaultConfig() {
        AppProperties.Rag r = props.rag();
        return new Config("default", r.searchMode(), r.rerankEnabled(), r.topK());
    }

    public List<Candidate> retrieve(UUID userId, UUID workspaceId, List<UUID> documentIds,
                                    String question, Config cfg) {
        float[] q = embeddings.embedOne(question);
        int pool = Math.max(props.rag().candidates(), cfg.topK());

        List<Candidate> vectorHits = vectors.vectorSearch(userId, workspaceId, documentIds, q, pool);
        List<Candidate> pooled;
        if (cfg.mode() == SearchMode.HYBRID) {
            List<Candidate> keywordHits = vectors.keywordSearch(userId, workspaceId, documentIds, question, q, pool);
            pooled = fuse(List.of(vectorHits, keywordHits), RRF_K, pool);
        } else {
            pooled = fuse(List.of(vectorHits), RRF_K, pool);
        }
        if (pooled.isEmpty()) return List.of();

        List<Candidate> ranked = cfg.rerank()
                ? reranker.rerank(question, pooled, cfg.topK())
                : pooled.stream().limit(cfg.topK()).toList();
        return ranked.stream().filter(this::confident).toList();
    }

    /** Grounding check: a chunk is only used if the retrieval is confident about it. */
    private boolean confident(Candidate c) {
        if (c.rerankScore() != null) {
            return c.rerankScore() >= props.rag().rerankMinScore();
        }
        return c.vectorScore() >= props.rag().minScore();
    }

    static List<Candidate> fuse(List<List<Candidate>> lists, int k, int limit) {
        Map<UUID, Double> scores = new HashMap<>();
        Map<UUID, Candidate> byId = new LinkedHashMap<>();
        for (List<Candidate> list : lists) {
            for (int rank = 0; rank < list.size(); rank++) {
                Candidate c = list.get(rank);
                scores.merge(c.chunkId(), 1.0 / (k + rank + 1), Double::sum);
                byId.putIfAbsent(c.chunkId(), c);
            }
        }
        return byId.values().stream()
                .map(c -> c.withFused(scores.get(c.chunkId())))
                .sorted(Comparator.comparingDouble(Candidate::fusedScore).reversed())
                .limit(limit)
                .toList();
    }
}
