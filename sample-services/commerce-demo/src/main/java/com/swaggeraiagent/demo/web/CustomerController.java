package com.swaggeraiagent.demo.web;

import com.swaggeraiagent.demo.data.DemoDataStore;
import com.swaggeraiagent.demo.domain.Customer;
import com.swaggeraiagent.demo.domain.Order;
import com.swaggeraiagent.demo.support.TenantResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/customers")
@Tag(name = "customers", description = "Customer master data")
class CustomerController {

    private final DemoDataStore store;
    private final TenantResolver tenants;

    CustomerController(DemoDataStore store, TenantResolver tenants) {
        this.store = store;
        this.tenants = tenants;
    }

    @GetMapping
    @Operation(operationId = "searchCustomers", summary = "Search customers",
            description = "Finds customers by part of their name, email address or city. "
                    + "Returns all customers when no query is given.")
    List<Customer> search(@AuthenticationPrincipal Jwt jwt,
                          @Parameter(description = "Text to match against name, email or city")
                          @RequestParam(name = "query", required = false) String query) {
        return store.searchCustomers(tenants.tenantOf(jwt), query);
    }

    @GetMapping("/{customerId}")
    @Operation(operationId = "getCustomer", summary = "Get customer profile",
            description = "Returns one customer's profile, including loyalty tier and city.")
    Customer get(@AuthenticationPrincipal Jwt jwt,
                 @Parameter(description = "Customer identifier, for example C-1001",
                         schema = @Schema(pattern = "^C-[0-9]{4}$")) @PathVariable String customerId) {
        return store.customer(tenants.tenantOf(jwt), customerId);
    }

    @GetMapping("/{customerId}/orders")
    @Operation(operationId = "getCustomerOrders", summary = "List a customer's orders",
            description = "Returns the customer's orders, newest first, with status and totals.")
    List<Order> orders(@AuthenticationPrincipal Jwt jwt,
                       @Parameter(description = "Customer identifier, for example C-1001",
                               schema = @Schema(pattern = "^C-[0-9]{4}$")) @PathVariable String customerId) {
        return store.ordersOf(tenants.tenantOf(jwt), customerId);
    }
}
