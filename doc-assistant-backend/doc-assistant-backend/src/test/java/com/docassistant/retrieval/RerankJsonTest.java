package com.docassistant.retrieval;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RerankJsonTest {

    @Test
    void extractsJsonObjectFromChattyReply() {
        String raw = "Sure! Here you go:\n```json\n{\"scores\":[{\"id\":1,\"score\":7}]}\n```";
        assertEquals("{\"scores\":[{\"id\":1,\"score\":7}]}", RerankService.extractJson(raw));
    }

    @Test
    void returnsInputWhenThereIsNoJson() {
        assertEquals("no json here", RerankService.extractJson("no json here"));
    }
}
