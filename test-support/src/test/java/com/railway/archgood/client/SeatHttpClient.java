package com.railway.archgood.client;

import com.railway.archgood.service.port.SeatDirectory;

/** Clean sample: the adapter depends on the port, not the other way round. */
public class SeatHttpClient implements SeatDirectory {

    @Override
    public void reserve() {
    }
}
