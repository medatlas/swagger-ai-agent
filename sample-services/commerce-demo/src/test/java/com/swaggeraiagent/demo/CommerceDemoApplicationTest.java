package com.swaggeraiagent.demo;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext
class CommerceDemoApplicationTest {

    @Autowired
    MockMvc mvc;

    private static JwtRequestPostProcessor tenant(String tenant) {
        return jwt().jwt(j -> j.subject("user-" + tenant).claim("tenant_id", tenant));
    }

    @Test
    void publishesOneOpenApiDocumentPerServiceWithoutAuthentication() throws Exception {
        mvc.perform(get("/v3/api-docs/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Customer Service"))
                .andExpect(jsonPath("$.paths['/customers/{customerId}'].get.operationId").value("getCustomer"))
                .andExpect(jsonPath("$.paths['/orders/{orderId}']").doesNotExist());
        mvc.perform(get("/v3/api-docs/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/orders/{orderId}/cancellation'].post['x-ai-agent']['risk-level']")
                        .value("HIGH"));
        mvc.perform(get("/v3/api-docs/shipping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/shipments/{shipmentId}'].get.operationId").value("getShipmentStatus"));
    }

    @Test
    void specDoesNotLeakTheSecurityPrincipalAsAParameter() throws Exception {
        mvc.perform(get("/v3/api-docs/customers"))
                .andExpect(content().string(not(containsString("\"jwt\""))));
    }

    @Test
    void businessEndpointsRequireABearerToken() throws Exception {
        mvc.perform(get("/customers")).andExpect(status().isUnauthorized());
    }

    @Test
    void tokenWithoutTenantIsForbidden() throws Exception {
        mvc.perform(get("/customers").with(jwt())).andExpect(status().isForbidden());
    }

    @Test
    void dataIsIsolatedByTenant() throws Exception {
        mvc.perform(get("/orders/O-5001").with(tenant("acme")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPED"));
        mvc.perform(get("/orders/O-5001").with(tenant("globex")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/customers").with(tenant("globex")))
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void searchMatchesNameEmailOrCity() throws Exception {
        mvc.perform(get("/customers").param("query", "seattle").with(tenant("acme")))
                .andExpect(jsonPath("$[0].customerId").value("C-1003"));
    }

    @Test
    void shipmentsAreFoundByOrder() throws Exception {
        mvc.perform(get("/shipments").param("orderId", "O-5001").with(tenant("acme")))
                .andExpect(jsonPath("$[0].carrier").value("UPS"));
    }

    @Test
    void shippedOrdersCannotBeCancelled() throws Exception {
        mvc.perform(get("/orders/O-5001/cancellation-eligibility").with(tenant("acme")))
                .andExpect(jsonPath("$.eligible").value(false));
        mvc.perform(post("/orders/O-5001/cancellation").with(tenant("acme"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"changed my mind\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void placedOrdersCanBeCancelled() throws Exception {
        mvc.perform(post("/orders/O-7001/cancellation").with(tenant("globex"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"duplicate order\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void cancellationRequiresAReason() throws Exception {
        mvc.perform(post("/orders/O-5002/cancellation").with(tenant("acme"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }
}
