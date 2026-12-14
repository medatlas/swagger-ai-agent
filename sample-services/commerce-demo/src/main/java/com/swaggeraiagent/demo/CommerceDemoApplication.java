package com.swaggeraiagent.demo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Sample downstream services (customers, orders, shipping) used to demonstrate the agent.
 *
 * <p>The app deliberately behaves like a real enterprise service: it validates the relayed user JWT itself and
 * isolates data by tenant, so the agent's identity propagation is exercised end to end. Not for production use.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class CommerceDemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(CommerceDemoApplication.class, args);
    }
}
