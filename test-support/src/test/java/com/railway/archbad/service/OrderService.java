package com.railway.archbad.service;

import com.railway.archbad.client.InventoryHttpClient;

import org.springframework.beans.factory.annotation.Autowired;

/** VIOLATIONS (sample): uses a concrete HTTP client instead of a port, field injection, System.out. */
public class OrderService {

    // deliberate violation for the ArchUnit test (field injection in a non-bean); not a real Spring bean
    @SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
    @Autowired
    private InventoryHttpClient inventory;

    public void place() {
        System.out.println("placing order");
        inventory.reserve();
    }
}
