package com.local.aiagentplatform.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Configuration
public class DiscussionExecutionConfiguration {

    @Bean(destroyMethod = "shutdown")
    public ExecutorService discussionExecutor() {
        return Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "discussion-runner");
            thread.setDaemon(true);
            return thread;
        });
    }
}