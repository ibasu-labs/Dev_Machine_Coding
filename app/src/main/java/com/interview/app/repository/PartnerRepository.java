package com.interview.app.repository;

import com.interview.app.enums.ParnterStatus;
import com.interview.app.model.DeliveryPartner;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class PartnerRepository {

    private final ConcurrentHashMap<String, DeliveryPartner> partners = new ConcurrentHashMap<>();

    public DeliveryPartner save(DeliveryPartner partner) {
        Objects.requireNonNull(partner, "Partner must not be null");
        DeliveryPartner existing = partners.putIfAbsent(partner.getPartnerId(), partner);
        if (existing != null) {
            throw new IllegalStateException("Partner ID already exists: " + partner.getPartnerId());
        }
        return partner;
    }

    public Optional<DeliveryPartner> findById(String partnerId) {
        if (partnerId == null || partnerId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(partners.get(partnerId));
    }

    public Optional<DeliveryPartner> findAvailable() {
        return partners.values().stream()
                .filter(partner -> partner.getStatus() == ParnterStatus.AVAILABLE)
                .findFirst();
    }

    public List<DeliveryPartner> findAll() {
        return List.copyOf(partners.values());
    }
}
