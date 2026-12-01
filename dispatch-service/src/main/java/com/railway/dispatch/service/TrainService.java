package com.railway.dispatch.service;

import java.util.List;

import com.railway.dispatch.domain.Train;
import com.railway.dispatch.domain.TrainRepository;
import com.railway.support.error.AlreadyExistsException;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The fleet: registering trains and taking them in and out of maintenance. */
@Service
@Transactional
@RequiredArgsConstructor
public class TrainService {

    private final TrainRepository trains;

    @Transactional(readOnly = true)
    public List<Train> list(Train.Status status) {
        return status == null ? trains.findAllByOrderByNumber() : trains.findByStatusOrderByNumber(status);
    }

    @Transactional(readOnly = true)
    public Train get(String number) {
        return trains.requireByNumber(number);
    }

    public Train register(String number, Train.Type type, int capacity) {
        if (trains.existsByNumber(number)) {
            throw AlreadyExistsException.of("Train", number);
        }
        return trains.save(new Train(number, type, capacity));
    }

    public Train setMaintenance(String number, boolean maintenance) {
        Train train = trains.requireByNumber(number);
        train.setMaintenance(maintenance);
        return train;
    }
}
