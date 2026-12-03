package com.interview.app.service;

import com.interview.app.enums.OrderStatus;
import com.interview.app.model.DeliveryPartner;
import com.interview.app.model.Order;
import com.interview.app.model.Rating;
import com.interview.app.repository.OrderRepository;
import com.interview.app.repository.PartnerRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RatingService {

    private final ConcurrentHashMap<String, Rating> ratingsByOrder = new ConcurrentHashMap<>();
    private final OrderRepository orderRepository;
    private final PartnerRepository partnerRepository;
    private final Clock clock;

    public RatingService(
            OrderRepository orderRepository,
            PartnerRepository partnerRepository,
            Clock clock) {
        this.orderRepository = orderRepository;
        this.partnerRepository = partnerRepository;
        this.clock = clock;
    }

    public Rating submitRating(String customerId, String orderId, double score) {
        if (!Double.isFinite(score) || score < 1.0 || score > 5.0) {
            throw new IllegalArgumentException("Rating must be between 1 and 5");
        }

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new NoSuchElementException("Order not found: " + orderId));
        if (!order.getCustomerId().equals(customerId)) {
            throw new SecurityException("Customer does not own order " + orderId);
        }
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new IllegalStateException("Only delivered orders can be rated");
        }

        String partnerId = order.getPartnerId();
        if (partnerId == null) {
            throw new IllegalStateException("Delivered order has no assigned partner");
        }
        DeliveryPartner partner = partnerRepository.findById(partnerId)
                .orElseThrow(() -> new NoSuchElementException(
                        "Delivery partner not found: " + partnerId));

        return ratingsByOrder.compute(orderId, (key, existing) -> {
            if (existing != null) {
                throw new IllegalStateException("Order has already been rated: " + orderId);
            }
            partner.addRating(score);
            return new Rating(orderId, customerId, partnerId, score, clock.instant());
        });
    }

    public Optional<Rating> findByOrderId(String orderId) {
        return Optional.ofNullable(ratingsByOrder.get(orderId));
    }

    public List<Rating> getRatings() {
        return List.copyOf(ratingsByOrder.values());
    }
}
