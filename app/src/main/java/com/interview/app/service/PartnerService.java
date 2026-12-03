package com.interview.app.service;

import com.interview.app.model.DeliveryPartner;
import com.interview.app.model.OrderEvent;
import com.interview.app.notification.NotificationService;
import com.interview.app.repository.PartnerRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

@Service
public class PartnerService {

    private final PartnerRepository partnerRepository;
    private final DispatchService dispatchService;
    private final NotificationService notificationService;

    public PartnerService(
            PartnerRepository partnerRepository,
            DispatchService dispatchService,
            NotificationService notificationService) {
        this.partnerRepository = partnerRepository;
        this.dispatchService = dispatchService;
        this.notificationService = notificationService;
    }

    public DeliveryPartner registerPartner(String name) {
        List<OrderEvent> events = new ArrayList<>();
        DeliveryPartner partner = dispatchService.withLock(() -> {
            DeliveryPartner registeredPartner =
                    partnerRepository.save(new DeliveryPartner(name));
            events.addAll(dispatchService.dispatchQueuedOrdersWhileLocked());
            return registeredPartner;
        });
        notificationService.publishEvents(events);
        return partner;
    }

    public DeliveryPartner getPartner(String partnerId) {
        return partnerRepository.findById(partnerId)
                .orElseThrow(() -> new NoSuchElementException(
                        "Delivery partner not found: " + partnerId));
    }

    public List<DeliveryPartner> getPartners() {
        return partnerRepository.findAll();
    }
}
