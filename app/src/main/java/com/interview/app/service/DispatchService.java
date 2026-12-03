package com.interview.app.service;

import com.interview.app.enums.OrderStauts;
import com.interview.app.enums.ParnterStatus;
import com.interview.app.model.DeliveryPartner;
import com.interview.app.model.Order;
import com.interview.app.model.OrderEvent;
import com.interview.app.notification.NotificationService;
import com.interview.app.repository.OrderRepository;
import com.interview.app.repository.PartnerRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

@Service
public class DispatchService {

    private final Deque<String> pendingOrderIds = new ArrayDeque<>();
    private final Set<String> queuedOrderIds = new HashSet<>();
    private final OrderRepository orderRepository;
    private final PartnerRepository partnerRepository;
    private final NotificationService notificationService;
    private final ReentrantLock coordinationLock = new ReentrantLock(true);

    public DispatchService(
            OrderRepository orderRepository,
            PartnerRepository partnerRepository,
            NotificationService notificationService) {
        this.orderRepository = orderRepository;
        this.partnerRepository = partnerRepository;
        this.notificationService = notificationService;
    }

    public <T> T withLock(Supplier<T> operation) {
        coordinationLock.lock();
        try {
            return operation.get();
        } finally {
            coordinationLock.unlock();
        }
    }

    public void withLock(Runnable operation) {
        withLock(() -> {
            operation.run();
            return null;
        });
    }

    public List<OrderEvent> enqueueWhileLocked(Order order) {
        assertLockHeld();
        if (order.getStatus() != OrderStauts.QUEUED) {
            throw new IllegalStateException("Only queued orders can enter the dispatch queue");
        }
        if (!queuedOrderIds.add(order.getOrderId())) {
            throw new IllegalStateException("Order is already in the dispatch queue");
        }
        pendingOrderIds.addLast(order.getOrderId());
        return dispatchWhileLocked();
    }

    public List<OrderEvent> dispatchQueuedOrdersWhileLocked() {
        assertLockHeld();
        return dispatchWhileLocked();
    }

    public int getPendingOrderCount() {
        return withLock(pendingOrderIds::size);
    }

    private List<OrderEvent> dispatchWhileLocked() {
        List<OrderEvent> assignmentEvents = new ArrayList<>();
        while (!pendingOrderIds.isEmpty()) {
            String orderId = pendingOrderIds.peekFirst();
            Optional<Order> maybeOrder = orderRepository.findById(orderId);
            if (maybeOrder.isEmpty() || maybeOrder.get().getStatus() != OrderStauts.QUEUED) {
                pendingOrderIds.removeFirst();
                queuedOrderIds.remove(orderId);
                continue;
            }

            Optional<DeliveryPartner> maybePartner = partnerRepository.findAvailable();
            if (maybePartner.isEmpty()) {
                break;
            }

            Order order = maybeOrder.get();
            DeliveryPartner partner = maybePartner.get();
            if (order.getStatus() != OrderStauts.QUEUED) {
                pendingOrderIds.removeFirst();
                queuedOrderIds.remove(orderId);
                continue;
            }
            if (partner.getStatus() != ParnterStatus.AVAILABLE) {
                break;
            }

            OrderEvent event = order.assignTo(partner.getPartnerId());
            partner.assignOrder(order.getOrderId());
            pendingOrderIds.removeFirst();
            queuedOrderIds.remove(orderId);
            notificationService.record(event);
            assignmentEvents.add(event);
        }
        return List.copyOf(assignmentEvents);
    }

    public void assertLockHeld() {
        if (!coordinationLock.isHeldByCurrentThread()) {
            throw new IllegalStateException(
                    "Dispatch queue changes must run inside the coordination lock");
        }
    }
}
