package com.swaggeraiagent;

import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Application tier (Tier 2) entry point: a modular monolith. See docs/adr/0001. */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class SwaggerAiAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(SwaggerAiAgentApplication.class, args);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Runs streamed chat turns; virtual threads suit the blocking model and HTTP calls. */
    @Bean(destroyMethod = "shutdown")
    ExecutorService chatExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
