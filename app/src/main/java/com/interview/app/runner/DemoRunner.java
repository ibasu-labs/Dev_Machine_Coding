package com.interview.app.runner;

import com.interview.app.enums.OrderStauts;
import com.interview.app.enums.ParnterStatus;
import com.interview.app.model.Customer;
import com.interview.app.model.DeliveryPartner;
import com.interview.app.model.Order;
import com.interview.app.model.OrderEvent;
import com.interview.app.model.Rating;
import com.interview.app.service.CustomerService;
import com.interview.app.service.OrderService;
import com.interview.app.service.PartnerService;
import com.interview.app.service.RatingService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class DemoRunner implements CommandLineRunner {

    private final CustomerService customerService;
    private final PartnerService partnerService;
    private final OrderService orderService;
    private final RatingService ratingService;

    public DemoRunner(
            CustomerService customerService,
            PartnerService partnerService,
            OrderService orderService,
            RatingService ratingService) {
        this.customerService = customerService;
        this.partnerService = partnerService;
        this.orderService = orderService;
        this.ratingService = ratingService;
    }

    @Override
    public void run(String... args) {
        List<Customer> customers = List.of(
                customerService.registerCustomer("Avery"),
                customerService.registerCustomer("Blake"),
                customerService.registerCustomer("Casey"));
        List<DeliveryPartner> partners = List.of(
                partnerService.registerPartner("Jordan"),
                partnerService.registerPartner("Morgan"));

        List<Order> orders = List.of(
                orderService.placeOrder(customers.get(0).getCustomerId(), "item-101", "Coffee"),
                orderService.placeOrder(customers.get(1).getCustomerId(), "item-102", "Tea"),
                orderService.placeOrder(customers.get(2).getCustomerId(), "item-103", "Bread"),
                orderService.placeOrder(customers.get(0).getCustomerId(), "item-104", "Milk"),
                orderService.placeOrder(customers.get(1).getCustomerId(), "item-105", "Apples"));

        requireCount(orders, OrderStauts.ASSIGNED, 2, "initial assignments");
        requireCount(orders, OrderStauts.QUEUED, 3, "initial queue");
        long busyPartners = partners.stream()
                .filter(partner -> partner.getStatus() == ParnterStatus.BUSY)
                .count();
        if (busyPartners != 2) {
            throw new IllegalStateException("Expected both delivery partners to be assigned");
        }
        System.out.println("Initial dispatch: 2 assigned, 3 queued");

        Order cancelledOrder = orders.get(0);
        orderService.cancelOrder(
                cancelledOrder.getCustomerId(), cancelledOrder.getOrderId());
        if (cancelledOrder.getStatus() != OrderStauts.CANCELLED
                || orders.get(2).getStatus() != OrderStauts.ASSIGNED) {
            throw new IllegalStateException("Cancellation did not dispatch the next queued order");
        }
        System.out.println("Cancelled order " + cancelledOrder.getOrderId()
                + "; assigned the next queued order");

        Order deliveredOrder = orders.get(1);
        orderService.pickUpOrder(
                deliveredOrder.getPartnerId(), deliveredOrder.getOrderId());
        boolean cancellationRejected = false;
        try {
            orderService.cancelOrder(
                    deliveredOrder.getCustomerId(), deliveredOrder.getOrderId());
        } catch (IllegalStateException expected) {
            cancellationRejected = true;
        }
        if (!cancellationRejected) {
            throw new IllegalStateException("Picked-up order was unexpectedly cancellable");
        }
        System.out.println("Pickup recorded; cancellation after pickup rejected");

        orderService.deliverOrder(
                deliveredOrder.getPartnerId(), deliveredOrder.getOrderId());
        if (orders.get(3).getStatus() != OrderStauts.ASSIGNED) {
            throw new IllegalStateException("Delivery did not dispatch the next queued order");
        }

        Rating rating = ratingService.submitRating(
                deliveredOrder.getCustomerId(), deliveredOrder.getOrderId(), 5.0);
        boolean duplicateRatingRejected = false;
        try {
            ratingService.submitRating(
                    deliveredOrder.getCustomerId(), deliveredOrder.getOrderId(), 4.0);
        } catch (IllegalStateException expected) {
            duplicateRatingRejected = true;
        }
        if (!duplicateRatingRejected) {
            throw new IllegalStateException("Duplicate rating was unexpectedly accepted");
        }
        System.out.println("Delivered order rated " + rating.getScore()
                + "; duplicate rating rejected");

        System.out.println("Order tracking history:");
        for (Order order : orders) {
            System.out.println("Order " + order.getOrderId() + " (" + order.getItemName() + ")");
            for (OrderEvent event : orderService.getOrderEvents(order.getOrderId())) {
                System.out.println("  " + event.getTimestamp() + " "
                        + event.getEventType() + " - " + event.getDescription());
            }
        }
    }

    private static void requireCount(
            List<Order> orders, OrderStauts status, long expected, String description) {
        long actual = orders.stream().filter(order -> order.getStatus() == status).count();
        if (actual != expected) {
            throw new IllegalStateException(
                    "Expected " + expected + " " + description + " but found " + actual);
        }
    }
}
