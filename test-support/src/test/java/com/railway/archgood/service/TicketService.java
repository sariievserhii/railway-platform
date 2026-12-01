package com.railway.archgood.service;

import com.railway.archgood.domain.Ticket;
import com.railway.archgood.service.port.SeatDirectory;

/** Clean sample: depends on the domain and on its own port, constructor-injected. */
public class TicketService {

    private final SeatDirectory seats;

    public TicketService(SeatDirectory seats) {
        this.seats = seats;
    }

    public Ticket book() {
        seats.reserve();
        return new Ticket();
    }
}
