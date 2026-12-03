package com.interview.app.notification;

import com.interview.app.enums.OrderStatus;
import com.interview.app.model.Order;
import com.interview.app.model.OrderEvent;
import com.interview.app.repository.OrderRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Logger;

@Service
public class NotificationService {

    private static final Logger LOGGER = Logger.getLogger(NotificationService.class.getName());

    private final ConcurrentHashMap<String, CopyOnWriteArrayList<OrderEvent>> eventsByOrder =
            new ConcurrentHashMap<>();
    private final OrderRepository orderRepository;

    public NotificationService(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public void record(OrderEvent event) {
        eventsByOrder.computeIfAbsent(event.getOrderId(), ignored -> new CopyOnWriteArrayList<>())
                .add(event);
    }

    public void publishEvents(List<OrderEvent> events) {
        events.forEach(this::publishEvent);
    }

    public List<OrderEvent> findByOrderId(String orderId) {
        List<OrderEvent> events = eventsByOrder.get(orderId);
        return events == null ? List.of() : List.copyOf(events);
    }

    private void publishEvent(OrderEvent event) {
        Order order = orderRepository.findById(event.getOrderId())
                .orElseThrow(() -> new NoSuchElementException(
                        "Order not found for event: " + event.getOrderId()));
        notifyCustomer(order.getCustomerId(), event);
        boolean partnerShouldBeNotified = event.getEventType() == OrderStatus.ASSIGNED
                || event.getEventType() == OrderStatus.PICKED_UP
                || event.getEventType() == OrderStatus.DELIVERED
                || (event.getEventType() == OrderStatus.CANCELLED
                        && order.getPartnerId() != null);
        if (partnerShouldBeNotified) {
            notifyPartner(order.getPartnerId(), event);
        }
    }

    public void notifyCustomer(String customerId, OrderEvent event) {
        LOGGER.info(() -> "Notify customer " + customerId + " for order "
                + event.getOrderId() + ": " + event.getDescription());
    }

    public void notifyPartner(String partnerId, OrderEvent event) {
        LOGGER.info(() -> "Notify delivery partner " + partnerId + " for order "
                + event.getOrderId() + ": " + event.getDescription());
    }
}
