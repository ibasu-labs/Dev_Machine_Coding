package com.interview.app.service;

import com.interview.app.enums.OrderStauts;
import com.interview.app.enums.ParnterStatus;
import com.interview.app.model.Customer;
import com.interview.app.model.DeliveryPartner;
import com.interview.app.model.Order;
import com.interview.app.model.OrderEvent;
import com.interview.app.service.RatingService;
import com.interview.app.notification.NotificationService;
import com.interview.app.repository.CustomerRepositry;
import com.interview.app.repository.OrderRepository;
import com.interview.app.repository.PartnerRepository;
import com.interview.app.scheduler.OrderTimeoutScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderDispatchTests {

    @Test
    void assignedCancellationReleasesPartnerAndDispatchesNextOrder() {
        try (TestSystem system = new TestSystem()) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order first = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");
            Order second = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-2", "Tea");
            assertEquals(OrderStauts.ASSIGNED, first.getStatus());
            assertEquals(OrderStauts.QUEUED, second.getStatus());

            system.orderService.cancelOrder(customer.getCustomerId(), first.getOrderId());

            assertEquals(OrderStauts.CANCELLED, first.getStatus());
            assertEquals(OrderStauts.ASSIGNED, second.getStatus());
            assertEquals(second.getOrderId(), partner.getActiveOrderId());
            assertEquals(ParnterStatus.BUSY, partner.getStatus());
            assertEquals(0, system.dispatchService.getPendingOrderCount());
            assertIterableEquals(
                    List.of(
                            OrderStauts.CREATED,
                            OrderStauts.QUEUED,
                            OrderStauts.ASSIGNED,
                            OrderStauts.CANCELLED),
                    system.orderService.getOrderEvents(first.getOrderId()).stream()
                            .map(OrderEvent::getEventType)
                            .toList());
            assertThrows(
                    IllegalStateException.class,
                    () -> system.orderService.cancelOrder(
                            customer.getCustomerId(), first.getOrderId()));
        }
    }

    @Test
    void cancellationValidatesOwnerBeforeChangingOrder() {
        try (TestSystem system = new TestSystem()) {
            Customer owner = system.customerService.registerCustomer("Owner");
            Customer other = system.customerService.registerCustomer("Other");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order order = system.orderService.placeOrder(
                    owner.getCustomerId(), "item-1", "Coffee");

            assertThrows(
                    SecurityException.class,
                    () -> system.orderService.cancelOrder(
                            other.getCustomerId(), order.getOrderId()));

            assertEquals(OrderStauts.ASSIGNED, order.getStatus());
            assertEquals(order.getOrderId(), partner.getActiveOrderId());
            system.orderService.cancelOrder(owner.getCustomerId(), order.getOrderId());
        }
    }

    @Test
    void pickupCannotBeCancelledAndDeliveryMakesPartnerAvailable() {
        try (TestSystem system = new TestSystem()) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order order = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");

            system.orderService.pickUpOrder(partner.getPartnerId(), order.getOrderId());
            assertThrows(
                    IllegalStateException.class,
                    () -> system.orderService.pickUpOrder(
                            partner.getPartnerId(), order.getOrderId()));
            assertThrows(
                    IllegalStateException.class,
                    () -> system.orderService.cancelOrder(
                            customer.getCustomerId(), order.getOrderId()));

            system.orderService.deliverOrder(partner.getPartnerId(), order.getOrderId());

            assertEquals(OrderStauts.DELIVERED, order.getStatus());
            assertEquals(ParnterStatus.AVAILABLE, partner.getStatus());
            assertNull(partner.getActiveOrderId());
            assertEquals(1, partner.getCompletedDeliveries());
            assertThrows(
                    IllegalStateException.class,
                    () -> system.orderService.deliverOrder(
                            partner.getPartnerId(), order.getOrderId()));
        }
    }

    @Test
    void unknownReferencesWrongPartnerAndInvalidItemsAreRejected() {
        try (TestSystem system = new TestSystem()) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            DeliveryPartner otherPartner = system.partnerService.registerPartner("Other");
            Order order = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");
            DeliveryPartner assignedPartner = order.getPartnerId().equals(partner.getPartnerId())
                    ? partner
                    : otherPartner;
            DeliveryPartner unassignedPartner = assignedPartner == partner
                    ? otherPartner
                    : partner;

            assertThrows(
                    NoSuchElementException.class,
                    () -> system.orderService.placeOrder("missing-customer", "item", "Name"));
            assertThrows(
                    NoSuchElementException.class,
                    () -> system.orderService.getOrder("missing-order"));
            assertThrows(
                    NoSuchElementException.class,
                    () -> system.orderService.cancelOrder(
                            customer.getCustomerId(), "missing-order"));
            assertThrows(
                    NoSuchElementException.class,
                    () -> system.orderService.pickUpOrder(
                            "missing-partner", order.getOrderId()));
            assertThrows(
                    IllegalStateException.class,
                    () -> system.orderService.pickUpOrder(
                            unassignedPartner.getPartnerId(), order.getOrderId()));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> system.orderService.placeOrder(
                            customer.getCustomerId(), "", "Coffee"));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> system.orderService.placeOrder(
                            customer.getCustomerId(), "item-2", " "));
            assertThrows(
                    NoSuchElementException.class,
                    () -> system.partnerService.getPartner("missing-partner"));
            assertEquals(ParnterStatus.BUSY, assignedPartner.getStatus());
        }
    }

    @Test
    void timeoutCancelsAnAssignedOrderAndDispatchesTheNextOrder() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        try (TestSystem system = new TestSystem(clock)) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order expiring = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");
            Order queued = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-2", "Tea");

            clock.advance(Duration.ofMinutes(29));
            assertFalse(system.timeoutScheduler.processTimeout(expiring.getOrderId()));
            assertEquals(OrderStauts.ASSIGNED, expiring.getStatus());
            clock.advance(Duration.ofMinutes(1));

            assertTrue(system.timeoutScheduler.processTimeout(expiring.getOrderId()));
            assertEquals(OrderStauts.CANCELLED, expiring.getStatus());
            assertEquals(OrderStauts.ASSIGNED, queued.getStatus());
            assertEquals(queued.getOrderId(), partner.getActiveOrderId());
        }
    }

    @Test
    void timeoutReleasesAssignedPartnerWhenNoOrdersAreWaiting() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        try (TestSystem system = new TestSystem(clock)) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order order = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");
            clock.advance(Duration.ofMinutes(31));

            assertTrue(system.timeoutScheduler.processTimeout(order.getOrderId()));

            assertEquals(OrderStauts.CANCELLED, order.getStatus());
            assertEquals(ParnterStatus.AVAILABLE, partner.getStatus());
            assertNull(partner.getActiveOrderId());
        }
    }

    @Test
    void timeoutDoesNotCancelAnOrderThatWasAlreadyPickedUp() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        try (TestSystem system = new TestSystem(clock)) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order order = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");
            system.orderService.pickUpOrder(partner.getPartnerId(), order.getOrderId());

            clock.advance(Duration.ofMinutes(31));

            assertFalse(system.timeoutScheduler.processTimeout(order.getOrderId()));
            assertEquals(OrderStauts.PICKED_UP, order.getStatus());
            assertEquals(ParnterStatus.BUSY, partner.getStatus());
            assertEquals(order.getOrderId(), partner.getActiveOrderId());
        }
    }

    @Test
    void ratingsRequireDeliveryValidScoreAndOneRatingPerOrder() {
        try (TestSystem system = new TestSystem()) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order order = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");
            assertThrows(
                    IllegalStateException.class,
                    () -> system.ratingService.submitRating(
                            customer.getCustomerId(), order.getOrderId(), 5.0));

            system.orderService.pickUpOrder(partner.getPartnerId(), order.getOrderId());
            system.orderService.deliverOrder(partner.getPartnerId(), order.getOrderId());

            assertThrows(
                    IllegalArgumentException.class,
                    () -> system.ratingService.submitRating(
                            customer.getCustomerId(), order.getOrderId(), 0.0));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> system.ratingService.submitRating(
                            customer.getCustomerId(), order.getOrderId(), 6.0));

            system.ratingService.submitRating(
                    customer.getCustomerId(), order.getOrderId(), 4.5);
            assertEquals(4.5, partner.getAverageRating());
            assertThrows(
                    IllegalStateException.class,
                    () -> system.ratingService.submitRating(
                            customer.getCustomerId(), order.getOrderId(), 5.0));
            assertEquals(1, partner.getRatingCount());
        }
    }

    @Test
    void cancelAndPickupRaceHasExactlyOneWinner() throws Exception {
        try (TestSystem system = new TestSystem()) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order order = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");

            List<Boolean> results = race(
                    () -> runIfAllowed(() -> system.orderService.cancelOrder(
                            customer.getCustomerId(), order.getOrderId())),
                    () -> runIfAllowed(() -> system.orderService.pickUpOrder(
                            partner.getPartnerId(), order.getOrderId())));

            assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
            if (order.getStatus() == OrderStauts.CANCELLED) {
                assertEquals(ParnterStatus.AVAILABLE, partner.getStatus());
                assertNull(partner.getActiveOrderId());
            } else {
                assertEquals(OrderStauts.PICKED_UP, order.getStatus());
                assertEquals(ParnterStatus.BUSY, partner.getStatus());
                assertEquals(order.getOrderId(), partner.getActiveOrderId());
            }
        }
    }

    @Test
    void pickupAndEarlyTimeoutRaceAllowsPickupBeforeExpiry() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        try (TestSystem system = new TestSystem(clock)) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order order = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");
            clock.advance(Duration.ofMinutes(29));

            List<Boolean> results = race(
                    () -> runIfAllowed(() -> system.orderService.pickUpOrder(
                            partner.getPartnerId(), order.getOrderId())),
                    () -> system.timeoutScheduler.processTimeout(order.getOrderId()));

            assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
            assertEquals(OrderStauts.PICKED_UP, order.getStatus());
            assertEquals(ParnterStatus.BUSY, partner.getStatus());
            assertEquals(order.getOrderId(), partner.getActiveOrderId());
        }
    }

    @Test
    void pickupRacingTimeoutAtDeadlineCannotReviveExpiredOrder() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        try (TestSystem system = new TestSystem(clock)) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order order = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");
            clock.advance(OrderTimeoutScheduler.ORDER_TIMEOUT);

            race(
                    () -> runIfAllowed(() -> system.orderService.pickUpOrder(
                            partner.getPartnerId(), order.getOrderId())),
                    () -> system.timeoutScheduler.processTimeout(order.getOrderId()));

            assertEquals(OrderStauts.CANCELLED, order.getStatus());
            assertEquals(ParnterStatus.AVAILABLE, partner.getStatus());
            assertNull(partner.getActiveOrderId());
        }
    }

    @Test
    void concurrentDuplicateDeliveriesOnlyCompleteOnce() throws Exception {
        try (TestSystem system = new TestSystem()) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order order = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");
            system.orderService.pickUpOrder(partner.getPartnerId(), order.getOrderId());

            List<Boolean> results = race(
                    () -> runIfAllowed(() -> system.orderService.deliverOrder(
                            partner.getPartnerId(), order.getOrderId())),
                    () -> runIfAllowed(() -> system.orderService.deliverOrder(
                            partner.getPartnerId(), order.getOrderId())));

            assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
            assertEquals(OrderStauts.DELIVERED, order.getStatus());
            assertEquals(1, partner.getCompletedDeliveries());
            assertEquals(ParnterStatus.AVAILABLE, partner.getStatus());
            assertNull(partner.getActiveOrderId());
        }
    }

    @Test
    void assignedCancellationRacingNewOrderCreationDoesNotDoubleAllocate() throws Exception {
        try (TestSystem system = new TestSystem()) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            Order assigned = system.orderService.placeOrder(
                    customer.getCustomerId(), "item-1", "Coffee");
            AtomicReference<Order> newOrder = new AtomicReference<>();

            List<Boolean> results = race(
                    () -> {
                        system.orderService.cancelOrder(
                                customer.getCustomerId(), assigned.getOrderId());
                        return true;
                    },
                    () -> {
                        newOrder.set(system.orderService.placeOrder(
                                customer.getCustomerId(), "item-2", "Tea"));
                        return true;
                    });

            assertTrue(results.stream().allMatch(Boolean::booleanValue));
            assertEquals(OrderStauts.CANCELLED, assigned.getStatus());
            assertNotNull(newOrder.get());
            assertEquals(OrderStauts.ASSIGNED, newOrder.get().getStatus());
            assertEquals(newOrder.get().getOrderId(), partner.getActiveOrderId());
            assertEquals(ParnterStatus.BUSY, partner.getStatus());
            assertEquals(0, system.dispatchService.getPendingOrderCount());
        }
    }

    @Test
    void oneHundredConcurrentOrdersWithOnePartnerLeaveNinetyNineQueued() throws Exception {
        try (TestSystem system = new TestSystem()) {
            Customer customer = system.customerService.registerCustomer("Customer");
            DeliveryPartner partner = system.partnerService.registerPartner("Partner");
            List<Order> orders = submitOrdersConcurrently(system, customer, 100);

            long assignedOrders = orders.stream()
                    .filter(order -> order.getStatus() == OrderStauts.ASSIGNED)
                    .count();
            assertEquals(1, assignedOrders);
            assertEquals(99, system.dispatchService.getPendingOrderCount());
            assertEquals(ParnterStatus.BUSY, partner.getStatus());
            assertNotNull(partner.getActiveOrderId());
            Order assignedOrder = system.orderService.getOrder(partner.getActiveOrderId());
            assertEquals(partner.getPartnerId(), assignedOrder.getPartnerId());
            assertEquals(OrderStauts.ASSIGNED, assignedOrder.getStatus());
            assertEquals(99, orders.stream()
                    .filter(order -> order.getStatus() == OrderStauts.QUEUED)
                    .count());
        }
    }

    @Test
    void tenPartnersAndOneHundredConcurrentOrdersHaveUniqueAssignments() throws Exception {
        try (TestSystem system = new TestSystem()) {
            Customer customer = system.customerService.registerCustomer("Customer");
            List<DeliveryPartner> partners = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                partners.add(system.partnerService.registerPartner("Partner " + i));
            }
            List<Order> orders = submitOrdersConcurrently(system, customer, 100);

            List<Order> assignedOrders = orders.stream()
                    .filter(order -> order.getStatus() == OrderStauts.ASSIGNED)
                    .toList();
            assertEquals(10, assignedOrders.size());
            assertEquals(90, system.dispatchService.getPendingOrderCount());
            assertEquals(90, orders.stream()
                    .filter(order -> order.getStatus() == OrderStauts.QUEUED)
                    .count());

            Set<String> assignedOrderIds = new HashSet<>();
            Set<String> assignedPartnerIds = new HashSet<>();
            for (Order order : assignedOrders) {
                assertTrue(assignedOrderIds.add(order.getOrderId()));
                assertTrue(assignedPartnerIds.add(order.getPartnerId()));
            }
            assertEquals(10, assignedPartnerIds.size());

            for (DeliveryPartner partner : partners) {
                assertEquals(ParnterStatus.BUSY, partner.getStatus());
                assertNotNull(partner.getActiveOrderId());
                assertTrue(assignedOrderIds.contains(partner.getActiveOrderId()));
                Order activeOrder = system.orderService.getOrder(partner.getActiveOrderId());
                assertEquals(partner.getPartnerId(), activeOrder.getPartnerId());
            }
        }
    }

    private static List<Order> submitOrdersConcurrently(
            TestSystem system, Customer customer, int orderCount) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(16);
        try {
            List<Future<Order>> futures = new ArrayList<>();
            for (int i = 0; i < orderCount; i++) {
                int itemNumber = i;
                futures.add(executor.submit(() -> {
                    start.await();
                    return system.orderService.placeOrder(
                            customer.getCustomerId(), "item-" + itemNumber, "Item " + itemNumber);
                }));
            }
            start.countDown();
            List<Order> orders = new ArrayList<>(orderCount);
            for (Future<Order> future : futures) {
                orders.add(future.get());
            }
            return orders;
        } finally {
            executor.shutdownNow();
        }
    }

    private static boolean runIfAllowed(Runnable operation) {
        try {
            operation.run();
            return true;
        } catch (IllegalStateException exception) {
            return false;
        }
    }

    private static <T> List<T> race(Callable<T> first, Callable<T> second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<T> firstResult = executor.submit(() -> {
                start.await();
                return first.call();
            });
            Future<T> secondResult = executor.submit(() -> {
                start.await();
                return second.call();
            });
            start.countDown();
            return List.of(firstResult.get(), secondResult.get());
        } finally {
            executor.shutdownNow();
        }
    }

    private static class TestSystem implements AutoCloseable {

        private final CustomerRepositry customerRepository = new CustomerRepositry();
        private final PartnerRepository partnerRepository = new PartnerRepository();
        private final OrderRepository orderRepository = new OrderRepository();
        private final Clock clock;
        private final ThreadPoolTaskScheduler taskScheduler;
        private final NotificationService notificationService;
        private final DispatchService dispatchService;
        private final CustomerService customerService;
        private final PartnerService partnerService;
        private final OrderTimeoutScheduler timeoutScheduler;
        private final OrderService orderService;
        private final RatingService ratingService;

        private TestSystem() {
            this(Clock.systemUTC());
        }

        private TestSystem(Clock clock) {
            this.clock = clock;
            this.taskScheduler = new ThreadPoolTaskScheduler();
            this.taskScheduler.setPoolSize(1);
            this.taskScheduler.setClock(clock);
            this.taskScheduler.initialize();
            this.notificationService = quietNotifications(orderRepository);
            this.dispatchService = new DispatchService(
                    orderRepository, partnerRepository, notificationService);
            this.customerService = new CustomerService(customerRepository);
            this.partnerService = new PartnerService(
                    partnerRepository, dispatchService, notificationService);
            this.timeoutScheduler = new OrderTimeoutScheduler(
                    orderRepository,
                    partnerRepository,
                    dispatchService,
                    notificationService,
                    clock,
                    taskScheduler);
            this.orderService = new OrderService(
                    customerRepository,
                    orderRepository,
                    partnerRepository,
                    dispatchService,
                    notificationService,
                    timeoutScheduler,
                    clock);
            this.ratingService = new RatingService(
                    orderRepository, partnerRepository, clock);
        }

        @Override
        public void close() {
            taskScheduler.destroy();
        }

        private static NotificationService quietNotifications(OrderRepository orderRepository) {
            return new NotificationService(orderRepository) {
                @Override
                public void notifyCustomer(String customerId, OrderEvent event) {
                }

                @Override
                public void notifyPartner(String partnerId, OrderEvent event) {
                }
            };
        }
    }

    private static class MutableClock extends Clock {

        private final AtomicReference<Instant> currentInstant;
        private final ZoneId zone;

        private MutableClock(Instant initialInstant) {
            this(initialInstant, ZoneId.of("UTC"));
        }

        private MutableClock(Instant initialInstant, ZoneId zone) {
            this.currentInstant = new AtomicReference<>(initialInstant);
            this.zone = zone;
        }

        private void advance(Duration duration) {
            currentInstant.updateAndGet(instant -> instant.plus(duration));
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(currentInstant.get(), zone);
        }

        @Override
        public Instant instant() {
            return currentInstant.get();
        }
    }
}
