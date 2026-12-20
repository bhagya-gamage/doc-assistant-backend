package com.docassistant.eval;

import com.docassistant.config.SearchMode;
import com.docassistant.retrieval.RetrievalService.Config;

import java.util.List;

public final class EvalPipelines {

    public static final List<String> ALL = List.of("vector", "vector+rerank", "hybrid", "hybrid+rerank");
    public static final List<String> DEFAULT = List.of("vector", "hybrid", "hybrid+rerank");

    private EvalPipelines() {}

    public static boolean isValid(String name) {
        return ALL.contains(name);
    }

    public static Config resolve(String name, int topK) {
        SearchMode mode = name.startsWith("hybrid") ? SearchMode.HYBRID : SearchMode.VECTOR;
        boolean rerank = name.endsWith("+rerank");
        return new Config(name, mode, rerank, topK);
    }
}
