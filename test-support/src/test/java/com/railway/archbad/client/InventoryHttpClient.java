package com.railway.archbad.client;

import com.railway.archbad.service.OrderService;

/** VIOLATION (sample): client -> service -> client is a package cycle. */
public class InventoryHttpClient {

    public void reserve() {
    }

    public OrderService owner() {
        return null;
    }
}
