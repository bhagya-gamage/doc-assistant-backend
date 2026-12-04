package com.docassistant.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class AsyncConfig {

    @Bean("ingestionExecutor")
    public ThreadPoolTaskExecutor ingestionExecutor(AppProperties props) {
        int n = Math.max(1, props.ingestion().concurrency());
        ThreadPoolTaskExecutor e = new ThreadPoolTaskExecutor();
        e.setCorePoolSize(n);
        e.setMaxPoolSize(n);
        e.setQueueCapacity(n);
        e.setThreadNamePrefix("ingest-");
        return e;
    }

    @Bean("chatExecutor")
    public ThreadPoolTaskExecutor chatExecutor() {
        ThreadPoolTaskExecutor e = new ThreadPoolTaskExecutor();
        e.setCorePoolSize(8);
        e.setMaxPoolSize(32);
        e.setQueueCapacity(50);
        e.setThreadNamePrefix("chat-stream-");
        return e;
    }

    @Bean("evalExecutor")
    public ThreadPoolTaskExecutor evalExecutor() {
        ThreadPoolTaskExecutor e = new ThreadPoolTaskExecutor();
        e.setCorePoolSize(1);
        e.setMaxPoolSize(2);
        e.setQueueCapacity(20);
        e.setThreadNamePrefix("eval-");
        return e;
    }
}
