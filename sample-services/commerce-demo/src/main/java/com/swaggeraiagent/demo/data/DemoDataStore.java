package com.swaggeraiagent.demo.data;

import com.swaggeraiagent.demo.domain.Customer;
import com.swaggeraiagent.demo.domain.CustomerTier;
import com.swaggeraiagent.demo.domain.Order;
import com.swaggeraiagent.demo.domain.OrderLine;
import com.swaggeraiagent.demo.domain.OrderStatus;
import com.swaggeraiagent.demo.domain.Shipment;
import com.swaggeraiagent.demo.domain.ShipmentStatus;
import com.swaggeraiagent.demo.support.NotFoundException;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tenant-partitioned in-memory data. Every lookup is scoped to a tenant, so a caller can never see another
 * tenant's records: a cross-tenant id is reported as "not found".
 */
@Repository
public class DemoDataStore {

    private final Map<String, TenantData> tenants = new ConcurrentHashMap<>();

    public DemoDataStore() {
        tenants.put("acme", acme());
        tenants.put("globex", globex());
    }

    public List<Customer> searchCustomers(String tenant, String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return data(tenant).customers.values().stream()
                .filter(c -> needle.isEmpty()
                        || c.name().toLowerCase(Locale.ROOT).contains(needle)
                        || c.email().toLowerCase(Locale.ROOT).contains(needle)
                        || c.city().toLowerCase(Locale.ROOT).contains(needle))
                .sorted(Comparator.comparing(Customer::customerId))
                .toList();
    }

    public Customer customer(String tenant, String customerId) {
        Customer customer = data(tenant).customers.get(customerId);
        if (customer == null) {
            throw new NotFoundException("Customer " + customerId + " not found");
        }
        return customer;
    }

    public List<Order> ordersOf(String tenant, String customerId) {
        customer(tenant, customerId);
        return data(tenant).orders.values().stream()
                .filter(o -> o.customerId().equals(customerId))
                .sorted(Comparator.comparing(Order::placedAt).reversed())
                .toList();
    }

    public Order order(String tenant, String orderId) {
        Order order = data(tenant).orders.get(orderId);
        if (order == null) {
            throw new NotFoundException("Order " + orderId + " not found");
        }
        return order;
    }

    public Order cancel(String tenant, String orderId) {
        order(tenant, orderId);
        return data(tenant).orders.compute(orderId, (id, current) -> current.cancel());
    }

    public List<Shipment> shipmentsOf(String tenant, String orderId) {
        order(tenant, orderId);
        return data(tenant).shipments.values().stream()
                .filter(s -> s.orderId().equals(orderId))
                .sorted(Comparator.comparing(Shipment::shipmentId))
                .toList();
    }

    public Shipment shipment(String tenant, String shipmentId) {
        Shipment shipment = data(tenant).shipments.get(shipmentId);
        if (shipment == null) {
            throw new NotFoundException("Shipment " + shipmentId + " not found");
        }
        return shipment;
    }

    private TenantData data(String tenant) {
        return tenants.computeIfAbsent(tenant, t -> new TenantData());
    }

    private static TenantData acme() {
        TenantData d = new TenantData();
        d.add(new Customer("C-1001", "Jane Cooper", "jane.cooper@example.com", "Chicago", CustomerTier.GOLD,
                LocalDate.of(1986, 4, 12)));
        d.add(new Customer("C-1002", "Marcus Lee", "marcus.lee@example.com", "Austin", CustomerTier.STANDARD,
                LocalDate.of(1992, 9, 3)));
        d.add(new Customer("C-1003", "Priya Shah", "priya.shah@example.com", "Seattle", CustomerTier.PLATINUM,
                LocalDate.of(1979, 1, 27)));

        d.add(new Order("O-5001", "C-1001", OrderStatus.SHIPPED, Instant.parse("2026-12-02T14:05:00Z"),
                new BigDecimal("249.90"), "USD", List.of(
                        new OrderLine("SKU-HEADSET", "Wireless headset", 1, new BigDecimal("199.90")),
                        new OrderLine("SKU-CASE", "Travel case", 1, new BigDecimal("50.00")))));
        d.add(new Order("O-5002", "C-1001", OrderStatus.PLACED, Instant.parse("2026-12-11T09:30:00Z"),
                new BigDecimal("89.00"), "USD", List.of(
                        new OrderLine("SKU-KEYBOARD", "Mechanical keyboard", 1, new BigDecimal("89.00")))));
        d.add(new Order("O-5003", "C-1002", OrderStatus.DELIVERED, Instant.parse("2026-11-20T17:45:00Z"),
                new BigDecimal("34.50"), "USD", List.of(
                        new OrderLine("SKU-CABLE", "USB-C cable (2 m)", 3, new BigDecimal("11.50")))));
        d.add(new Order("O-5004", "C-1003", OrderStatus.PACKED, Instant.parse("2026-12-12T11:10:00Z"),
                new BigDecimal("1299.00"), "USD", List.of(
                        new OrderLine("SKU-LAPTOP", "Ultrabook 14\"", 1, new BigDecimal("1299.00")))));

        d.add(new Shipment("S-9001", "O-5001", "UPS", ShipmentStatus.IN_TRANSIT, "Indianapolis, IN",
                LocalDate.of(2026, 12, 16), Instant.parse("2026-12-13T22:40:00Z")));
        d.add(new Shipment("S-9002", "O-5003", "FedEx", ShipmentStatus.DELIVERED, "Austin, TX",
                LocalDate.of(2026, 11, 24), Instant.parse("2026-11-24T15:12:00Z")));
        return d;
    }

    private static TenantData globex() {
        TenantData d = new TenantData();
        d.add(new Customer("C-2001", "Hank Scorpio", "hank@globex.example", "Cypress Creek", CustomerTier.PLATINUM,
                LocalDate.of(1970, 6, 1)));
        d.add(new Order("O-7001", "C-2001", OrderStatus.PLACED, Instant.parse("2026-12-10T08:00:00Z"),
                new BigDecimal("5400.00"), "USD", List.of(
                        new OrderLine("SKU-HAMMOCK", "Executive hammock", 2, new BigDecimal("2700.00")))));
        return d;
    }

    private static final class TenantData {
        final Map<String, Customer> customers = new ConcurrentHashMap<>();
        final Map<String, Order> orders = new ConcurrentHashMap<>();
        final Map<String, Shipment> shipments = new ConcurrentHashMap<>();

        void add(Customer c) { customers.put(c.customerId(), c); }
        void add(Order o) { orders.put(o.orderId(), o); }
        void add(Shipment s) { shipments.put(s.shipmentId(), s); }
    }
}
