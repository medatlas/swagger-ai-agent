package com.swaggeraiagent.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.indexing.api.IndexMaintenance;
import com.swaggeraiagent.ingestion.api.IngestionApi;
import com.swaggeraiagent.orchestration.api.AgentConversation;
import com.swaggeraiagent.orchestration.api.ChatOutcome;
import com.swaggeraiagent.orchestration.api.OutcomeStatus;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.web.config.SecurityConfiguration;
import com.swaggeraiagent.web.support.CallerResolver;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest
@Import({SecurityConfiguration.class, CallerResolver.class})
@TestPropertySource(properties = "spring.security.oauth2.resourceserver.jwt.issuer-uri=http://issuer.test")
class ApiSecurityTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AgentConversation agent;
    @MockitoBean
    private ServiceCatalog catalog;
    @MockitoBean
    private IngestionApi ingestion;
    @MockitoBean
    private CapabilityRegistry registry;
    @MockitoBean
    private IndexMaintenance index;

    @Test
    void anonymousRequestsAreRejected() throws Exception {
        mvc.perform(get("/api/v1/conversations")).andExpect(status().isUnauthorized());
    }

    @Test
    void usersCannotReachAdministration() throws Exception {
        mvc.perform(get("/api/v1/admin/services").with(user())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/services").with(admin())).andExpect(status().isOk());
    }

    @Test
    void tokensWithoutTenantAreRejected() throws Exception {
        mvc.perform(get("/api/v1/me").with(jwt().jwt(j -> j.subject("x"))
                        .authorities(new SimpleGrantedAuthority("ROLE_agent-user"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void chatReturnsOutcomeAndCorrelationId() throws Exception {
        UUID id = UUID.randomUUID();
        when(agent.send(any(), any())).thenReturn(new ChatOutcome(id, OutcomeStatus.ANSWERED, "Hi", List.of(), 0, 3));

        mvc.perform(post("/api/v1/chat").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "corr-12345678")
                        .content("{\"message\":\"hello\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "corr-12345678"))
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.conversationId").value(id.toString()));
    }

    @Test
    void validationAndPlatformErrorsBecomeProblemDetails() throws Exception {
        mvc.perform(post("/api/v1/chat").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.correlationId").exists());

        when(agent.send(any(), any())).thenThrow(new PlatformException(ErrorCode.MODEL_UNAVAILABLE, "no model"));
        mvc.perform(post("/api/v1/chat").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hello\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MODEL_UNAVAILABLE"));
    }

    @Test
    void meReflectsTheTokenIdentity() throws Exception {
        mvc.perform(get("/api/v1/me").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.tenant").value("acme"))
                .andExpect(jsonPath("$.roles[0]").value("agent-admin"));
    }

    private static JwtRequestPostProcessor user() {
        return token("alice", "agent-user");
    }

    private static JwtRequestPostProcessor admin() {
        return token("admin", "agent-user", "agent-admin");
    }

    private static JwtRequestPostProcessor token(String username, String... roles) {
        return jwt().jwt(j -> j.subject(username).claim("preferred_username", username).claim("tenant_id", "acme")
                        .claim("realm_access", Map.of("roles", List.of(roles))))
                .authorities(java.util.Arrays.stream(roles)
                        .<GrantedAuthority>map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList());
    }
}
