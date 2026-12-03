package com.interview.app.model;

import com.interview.app.enums.OrderStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrderLifecycleTests {

    @Test
    void successfulTransitionsUpdateTimestampsAndCreateEvents() {
        Order order = new Order("customer-1", "item-1", "Coffee");

        assertEquals(OrderStatus.CREATED, order.getStatus());
        assertEquals(OrderStatus.QUEUED, order.queue().getEventType());
        assertEquals(OrderStatus.ASSIGNED, order.assignTo("partner-1").getEventType());
        assertNotNull(order.getAssignedAt());
        assertEquals(OrderStatus.PICKED_UP, order.pickUp().getEventType());
        assertNotNull(order.getPickedUpAt());
        assertEquals(OrderStatus.DELIVERED, order.deliver().getEventType());
        assertNotNull(order.getDeliveredAt());
        assertEquals(OrderStatus.DELIVERED, order.getStatus());
    }

    @Test
    void assignmentIsAllowedDirectlyFromCreated() {
        Order order = new Order("customer-1", "item-1", "Coffee");

        assertEquals(OrderStatus.ASSIGNED, order.assignTo("partner-1").getEventType());
        assertEquals("partner-1", order.getPartnerId());
    }

    @Test
    void cancellationIsAllowedBeforePickupButNotAfter() {
        Order assignedOrder = new Order("customer-1", "item-1", "Coffee");
        assignedOrder.queue();
        assignedOrder.assignTo("partner-1");
        assertEquals(OrderStatus.CANCELLED, assignedOrder.cancel().getEventType());

        Order pickedUpOrder = new Order("customer-2", "item-2", "Tea");
        pickedUpOrder.queue();
        pickedUpOrder.assignTo("partner-2");
        pickedUpOrder.pickUp();
        assertThrows(IllegalStateException.class, pickedUpOrder::cancel);
    }

    @Test
    void customerAndOrderRejectMissingRequiredValues() {
        assertThrows(IllegalArgumentException.class, () -> new Customer(" "));
        assertThrows(
                IllegalArgumentException.class,
                () -> new Order("customer-1", " ", "Coffee"));
    }
}
