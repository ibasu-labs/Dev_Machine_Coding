package com.interview.app.scheduler;

import com.interview.app.enums.OrderStauts;
import com.interview.app.enums.ParnterStatus;
import com.interview.app.model.DeliveryPartner;
import com.interview.app.model.Order;
import com.interview.app.model.OrderEvent;
import com.interview.app.notification.NotificationService;
import com.interview.app.repository.OrderRepository;
import com.interview.app.repository.PartnerRepository;
import com.interview.app.service.DispatchService;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.TaskScheduler;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.logging.Level;
import java.util.logging.Logger;

@Component
public class OrderTimeoutScheduler {

    public static final Duration ORDER_TIMEOUT = Duration.ofMinutes(30);

    private static final Logger LOGGER =
            Logger.getLogger(OrderTimeoutScheduler.class.getName());

    private final OrderRepository orderRepository;
    private final PartnerRepository partnerRepository;
    private final DispatchService dispatchService;
    private final NotificationService notificationService;
    private final Clock clock;
    private final TaskScheduler taskScheduler;

    public OrderTimeoutScheduler(
            OrderRepository orderRepository,
            PartnerRepository partnerRepository,
            DispatchService dispatchService,
            NotificationService notificationService,
            Clock clock,
            TaskScheduler taskScheduler) {
        this.orderRepository = orderRepository;
        this.partnerRepository = partnerRepository;
        this.dispatchService = dispatchService;
        this.notificationService = notificationService;
        this.clock = clock;
        this.taskScheduler = taskScheduler;
    }

    public void scheduleTimeout(String orderId, Instant createdAt) {
        taskScheduler.schedule(() -> {
            try {
                processTimeout(orderId);
            } catch (RuntimeException exception) {
                LOGGER.log(Level.SEVERE, "Failed to process timeout for order " + orderId, exception);
                throw exception;
            }
        }, createdAt.plus(ORDER_TIMEOUT));
    }

    public boolean processTimeout(String orderId) {
        List<OrderEvent> events = new ArrayList<>();
        boolean cancelled = dispatchService.withLock(
                () -> processTimeoutWhileLocked(orderId, events));
        notificationService.publishEvents(events);
        return cancelled;
    }

    public boolean processTimeoutWhileLocked(String orderId, List<OrderEvent> events) {
        dispatchService.assertLockHeld();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new NoSuchElementException("Order not found: " + orderId));
        Duration elapsed = Duration.between(order.getCreatedAt(), clock.instant());
        if (elapsed.compareTo(ORDER_TIMEOUT) < 0) {
            scheduleTimeout(orderId, order.getCreatedAt());
            return false;
        }

        OrderStauts status = order.getStatus();
        if (status != OrderStauts.CREATED
                && status != OrderStauts.QUEUED
                && status != OrderStauts.ASSIGNED) {
            return false;
        }

        DeliveryPartner partner = null;
        if (status == OrderStauts.ASSIGNED) {
            String partnerId = order.getPartnerId();
            if (partnerId == null) {
                throw new IllegalStateException("Assigned order has no delivery partner");
            }
            partner = partnerRepository.findById(partnerId)
                    .orElseThrow(() -> new NoSuchElementException(
                            "Delivery partner not found: " + partnerId));
            if (!orderId.equals(partner.getActiveOrderId())
                    || partner.getStatus() != ParnterStatus.BUSY) {
                throw new IllegalStateException("Assigned order and partner state do not match");
            }
        }

        OrderEvent event = order.cancel();
        if (partner != null) {
            partner.releaseOrder(orderId);
        }
        notificationService.record(event);
        events.add(event);
        events.addAll(dispatchService.dispatchQueuedOrdersWhileLocked());
        return true;
    }

    public boolean hasExpired(Instant createdAt) {
        return Duration.between(createdAt, clock.instant()).compareTo(ORDER_TIMEOUT) >= 0;
    }
}
