package com.swaggeraiagent.demo.web;

import com.swaggeraiagent.demo.data.DemoDataStore;
import com.swaggeraiagent.demo.domain.CancellationEligibility;
import com.swaggeraiagent.demo.domain.Order;
import com.swaggeraiagent.demo.support.TenantResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.extensions.Extension;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders")
@Tag(name = "orders", description = "Order management")
class OrderController {

    private static final String ORDER_ID = "^O-[0-9]{4}$";

    private final DemoDataStore store;
    private final TenantResolver tenants;

    OrderController(DemoDataStore store, TenantResolver tenants) {
        this.store = store;
        this.tenants = tenants;
    }

    @GetMapping("/{orderId}")
    @Operation(operationId = "getOrder", summary = "Get order details",
            description = "Returns an order with its status, line items and total amount.")
    Order get(@AuthenticationPrincipal Jwt jwt,
              @Parameter(description = "Order identifier, for example O-5001", schema = @Schema(pattern = ORDER_ID))
              @PathVariable String orderId) {
        return store.order(tenants.tenantOf(jwt), orderId);
    }

    @GetMapping("/{orderId}/cancellation-eligibility")
    @Operation(operationId = "checkCancellationEligibility", summary = "Check if an order can be cancelled",
            description = "Tells whether the order can still be cancelled and why. Read-only; does not cancel.")
    CancellationEligibility eligibility(@AuthenticationPrincipal Jwt jwt,
                                        @Parameter(description = "Order identifier, for example O-5001",
                                                schema = @Schema(pattern = ORDER_ID)) @PathVariable String orderId) {
        return store.order(tenants.tenantOf(jwt), orderId).cancellationEligibility();
    }

    /**
     * A business-critical write. The {@code x-ai-agent} hint documents that; the agent's policy denies writes in
     * the pilot, so this operation is discovered and governed but never executed by the agent.
     */
    @PostMapping("/{orderId}/cancellation")
    @Operation(operationId = "cancelOrder", summary = "Cancel an order",
            description = "Cancels an order that has not shipped yet. Irreversible.",
            extensions = @Extension(name = "ai-agent", properties = {
                    @ExtensionProperty(name = "operation-type", value = "WRITE"),
                    @ExtensionProperty(name = "risk-level", value = "HIGH")}))
    Order cancel(@AuthenticationPrincipal Jwt jwt,
                 @Parameter(description = "Order identifier, for example O-5001", schema = @Schema(pattern = ORDER_ID))
                 @PathVariable String orderId,
                 @Valid @RequestBody CancellationRequest request) {
        return store.cancel(tenants.tenantOf(jwt), orderId);
    }

    record CancellationRequest(@NotBlank @Size(max = 200) String reason) {
    }
}
