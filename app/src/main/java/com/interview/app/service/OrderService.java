package com.interview.app.service;

import com.interview.app.enums.OrderStauts;
import com.interview.app.enums.ParnterStatus;
import com.interview.app.model.DeliveryPartner;
import com.interview.app.model.Order;
import com.interview.app.model.OrderEvent;
import com.interview.app.notification.NotificationService;
import com.interview.app.repository.CustomerRepositry;
import com.interview.app.repository.OrderRepository;
import com.interview.app.repository.PartnerRepository;
import com.interview.app.scheduler.OrderTimeoutScheduler;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;

@Service
public class OrderService {

    private final CustomerRepositry customerRepository;
    private final OrderRepository orderRepository;
    private final PartnerRepository partnerRepository;
    private final DispatchService dispatchService;
    private final NotificationService notificationService;
    private final OrderTimeoutScheduler timeoutScheduler;
    private final Clock clock;

    public OrderService(
            CustomerRepositry customerRepository,
            OrderRepository orderRepository,
            PartnerRepository partnerRepository,
            DispatchService dispatchService,
            NotificationService notificationService,
            OrderTimeoutScheduler timeoutScheduler,
            Clock clock) {
        this.customerRepository = customerRepository;
        this.orderRepository = orderRepository;
        this.partnerRepository = partnerRepository;
        this.dispatchService = dispatchService;
        this.notificationService = notificationService;
        this.timeoutScheduler = timeoutScheduler;
        this.clock = clock;
    }

    public Order placeOrder(String customerId, String itemId, String itemName) {
        List<OrderEvent> events = new ArrayList<>();
        Order order = dispatchService.withLock(() -> {
            if (customerRepository.findById(customerId).isEmpty()) {
                throw new NoSuchElementException("Customer not found: " + customerId);
            }
            Order createdOrder = orderRepository.save(
                    new Order(customerId, itemId, itemName, clock.instant()));
            OrderEvent creationEvent = createdOrder.getCreationEvent();
            notificationService.record(creationEvent);
            events.add(creationEvent);
            OrderEvent queuedEvent = createdOrder.queue();
            notificationService.record(queuedEvent);
            events.add(queuedEvent);
            events.addAll(dispatchService.enqueueWhileLocked(createdOrder));
            timeoutScheduler.scheduleTimeout(
                    createdOrder.getOrderId(), createdOrder.getCreatedAt());
            return createdOrder;
        });
        notificationService.publishEvents(events);
        return order;
    }

    public Order cancelOrder(String customerId, String orderId) {
        List<OrderEvent> events = new ArrayList<>();
        Order order = dispatchService.withLock(() -> {
            Order currentOrder = findOrder(orderId);
            if (!Objects.equals(customerId, currentOrder.getCustomerId())) {
                throw new SecurityException(
                        "Customer " + customerId + " does not own order " + orderId);
            }

            DeliveryPartner partner = null;
            if (currentOrder.getStatus() == OrderStauts.ASSIGNED) {
                String partnerId = currentOrder.getPartnerId();
                if (partnerId == null) {
                    throw new IllegalStateException("Assigned order has no delivery partner");
                }
                partner = findPartner(partnerId);
                requireActiveOrder(currentOrder, partner);
            }

            OrderEvent event = currentOrder.cancel();
            if (partner != null) {
                partner.releaseOrder(orderId);
            }
            record(event, events);
            events.addAll(dispatchService.dispatchQueuedOrdersWhileLocked());
            return currentOrder;
        });
        notificationService.publishEvents(events);
        return order;
    }

    public Order pickUpOrder(String partnerId, String orderId) {
        List<OrderEvent> events = new ArrayList<>();
        PickupOutcome outcome = dispatchService.withLock(() -> {
            Order currentOrder = findOrder(orderId);
            boolean expired = timeoutScheduler.hasExpired(currentOrder.getCreatedAt())
                    && timeoutScheduler.processTimeoutWhileLocked(orderId, events);
            if (expired) {
                return new PickupOutcome(currentOrder, true);
            }
            if (currentOrder.getStatus() != OrderStauts.ASSIGNED) {
                throw new IllegalStateException(
                        "Only assigned orders can be picked up: " + currentOrder.getStatus());
            }
            DeliveryPartner partner = findPartner(partnerId);
            requireAssignedPartner(currentOrder, partner);
            OrderEvent event = currentOrder.pickUp();
            record(event, events);
            return new PickupOutcome(currentOrder, false);
        });
        notificationService.publishEvents(events);
        if (outcome.expired()) {
            throw new IllegalStateException("Order timed out before pickup");
        }
        return outcome.order();
    }

    public Order deliverOrder(String partnerId, String orderId) {
        List<OrderEvent> events = new ArrayList<>();
        Order order = dispatchService.withLock(() -> {
            Order currentOrder = findOrder(orderId);
            if (currentOrder.getStatus() != OrderStauts.PICKED_UP) {
                throw new IllegalStateException(
                        "Only picked-up orders can be delivered: " + currentOrder.getStatus());
            }
            DeliveryPartner partner = findPartner(partnerId);
            requireAssignedPartner(currentOrder, partner);
            OrderEvent event = currentOrder.deliver();
            partner.completeOrder(orderId);
            record(event, events);
            events.addAll(dispatchService.dispatchQueuedOrdersWhileLocked());
            return currentOrder;
        });
        notificationService.publishEvents(events);
        return order;
    }

    public Order getOrder(String orderId) {
        return findOrder(orderId);
    }

    public List<OrderEvent> getOrderEvents(String orderId) {
        findOrder(orderId);
        return notificationService.findByOrderId(orderId);
    }

    private void record(OrderEvent event, List<OrderEvent> events) {
        notificationService.record(event);
        events.add(event);
    }

    private Order findOrder(String orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new NoSuchElementException("Order not found: " + orderId));
    }

    private DeliveryPartner findPartner(String partnerId) {
        return partnerRepository.findById(partnerId)
                .orElseThrow(() -> new NoSuchElementException(
                        "Delivery partner not found: " + partnerId));
    }

    private void requireAssignedPartner(Order order, DeliveryPartner partner) {
        if (!partner.getPartnerId().equals(order.getPartnerId())) {
            throw new IllegalStateException("Order is not assigned to this partner");
        }
        requireActiveOrder(order, partner);
    }

    private void requireActiveOrder(Order order, DeliveryPartner partner) {
        if (!order.getOrderId().equals(partner.getActiveOrderId())
                || partner.getStatus() != ParnterStatus.BUSY) {
            throw new IllegalStateException("Order and partner active state do not match");
        }
    }

    private record PickupOutcome(Order order, boolean expired) {
    }
}
