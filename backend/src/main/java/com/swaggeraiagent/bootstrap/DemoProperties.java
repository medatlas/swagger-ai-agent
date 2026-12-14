package com.swaggeraiagent.bootstrap;

import com.swaggeraiagent.discovery.api.CredentialMode;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Services registered by the {@code demo} profile. */
@ConfigurationProperties("agent.demo")
public record DemoProperties(@DefaultValue List<DemoService> services) {

    /** One demo registration. */
    public record DemoService(String id, String displayName, String baseUrl, String specPath, String domain,
                              CredentialMode credentialMode) {
    }
}
