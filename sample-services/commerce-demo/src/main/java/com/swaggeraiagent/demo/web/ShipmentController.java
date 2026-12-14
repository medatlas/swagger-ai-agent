package com.swaggeraiagent.demo.web;

import com.swaggeraiagent.demo.data.DemoDataStore;
import com.swaggeraiagent.demo.domain.Shipment;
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
@RequestMapping("/shipments")
@Tag(name = "shipments", description = "Shipment tracking")
class ShipmentController {

    private final DemoDataStore store;
    private final TenantResolver tenants;

    ShipmentController(DemoDataStore store, TenantResolver tenants) {
        this.store = store;
        this.tenants = tenants;
    }

    @GetMapping
    @Operation(operationId = "findShipmentsByOrder", summary = "Find shipments for an order",
            description = "Returns the shipments created for an order, with carrier, tracking status, "
                    + "last known location and estimated delivery date.")
    List<Shipment> byOrder(@AuthenticationPrincipal Jwt jwt,
                           @Parameter(description = "Order identifier, for example O-5001", required = true,
                                   schema = @Schema(pattern = "^O-[0-9]{4}$"))
                           @RequestParam String orderId) {
        return store.shipmentsOf(tenants.tenantOf(jwt), orderId);
    }

    @GetMapping("/{shipmentId}")
    @Operation(operationId = "getShipmentStatus", summary = "Get shipment status",
            description = "Returns the tracking status, last known location and estimated delivery of a shipment.")
    Shipment status(@AuthenticationPrincipal Jwt jwt,
                    @Parameter(description = "Shipment identifier, for example S-9001",
                            schema = @Schema(pattern = "^S-[0-9]{4}$")) @PathVariable String shipmentId) {
        return store.shipment(tenants.tenantOf(jwt), shipmentId);
    }
}
