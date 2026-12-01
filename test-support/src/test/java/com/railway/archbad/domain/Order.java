package com.railway.archbad.domain;

import com.railway.archbad.api.OrderDto;

/** VIOLATION (sample): the domain depends on the web layer. */
public class Order {

    public OrderDto toDto() {
        return new OrderDto();
    }
}
