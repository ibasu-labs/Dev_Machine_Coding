package com.interview.app.model;

import com.interview.app.enums.OrderStauts;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrderLifecycleTests {

    @Test
    void successfulTransitionsUpdateTimestampsAndCreateEvents() {
        Order order = new Order("customer-1", "item-1", "Coffee");

        assertEquals(OrderStauts.CREATED, order.getStatus());
        assertEquals(OrderStauts.CREATED, order.getCreationEvent().getEventType());
        assertEquals(order.getCreatedAt(), order.getCreationEvent().getTimestamp());
        assertEquals(OrderStauts.QUEUED, order.queue().getEventType());
        assertEquals(OrderStauts.ASSIGNED, order.assignTo("partner-1").getEventType());
        assertNotNull(order.getAssignedAt());
        assertEquals(OrderStauts.PICKED_UP, order.pickUp().getEventType());
        assertNotNull(order.getPickedUpAt());
        assertEquals(OrderStauts.DELIVERED, order.deliver().getEventType());
        assertNotNull(order.getDeliveredAt());
        assertEquals(OrderStauts.DELIVERED, order.getStatus());
    }

    @Test
    void assignmentIsAllowedDirectlyFromCreated() {
        Order order = new Order("customer-1", "item-1", "Coffee");

        assertEquals(OrderStauts.ASSIGNED, order.assignTo("partner-1").getEventType());
        assertEquals("partner-1", order.getPartnerId());
    }

    @Test
    void cancellationIsAllowedBeforePickupButNotAfter() {
        Order assignedOrder = new Order("customer-1", "item-1", "Coffee");
        assignedOrder.queue();
        assignedOrder.assignTo("partner-1");
        assertEquals(OrderStauts.CANCELLED, assignedOrder.cancel().getEventType());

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
