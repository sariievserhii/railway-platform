package com.railway.dispatch.service;

import java.time.Instant;
import java.util.List;

import com.railway.dispatch.domain.LineAvailability;
import com.railway.dispatch.domain.LineAvailabilityRepository;
import com.railway.dispatch.domain.Train;
import com.railway.dispatch.domain.TrainRepository;
import com.railway.dispatch.domain.Trip;
import com.railway.dispatch.domain.TripRepository;
import com.railway.dispatch.service.port.LineDirectory;
import com.railway.dispatch.service.port.LineInfo;
import com.railway.support.error.BusinessRuleViolationException;
import com.railway.support.error.InvalidReferenceException;
import com.railway.support.error.NotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Books a train onto a line.
 * <p>
 * Concurrency, in lock order (the same order {@link LineClosureService} uses, so the two never deadlock):
 * <ol>
 *   <li><b>Line row, shared lock</b> ({@code FOR SHARE} on dispatch's own record of the line): re-checks the state
 *       inside the transaction. Line-service said OPEN a moment ago, but the line may have been closed since;
 *       a closure in progress makes us wait, and a closure that already happened makes us reject the booking.
 *       Without this, a trip could be booked on a line closed between the check and the commit.</li>
 *   <li><b>Train row, exclusive lock</b> ({@code FOR UPDATE}): many dispatchers may book the same train at once;
 *       exactly one wins, the others see it ASSIGNED. A partial unique index (one active trip per train) backs this
 *       up in the database.</li>
 * </ol>
 * The remote call to line-service runs first, <b>outside</b> any transaction, so a slow line-service never holds a
 * DB connection or a lock. Both lock waits are bounded (3 s) and end in a clean 409.
 */
@Service
public class TripSchedulingService {

    private final TrainRepository trains;
    private final TripRepository trips;
    private final LineAvailabilityRepository lineStates;
    private final LineDirectory lines;
    private final TripEvents events;
    private final TransactionTemplate tx;

    public TripSchedulingService(TrainRepository trains, TripRepository trips, LineAvailabilityRepository lineStates,
                                 LineDirectory lines, TripEvents events, PlatformTransactionManager transactionManager) {
        this.trains = trains;
        this.trips = trips;
        this.lineStates = lineStates;
        this.lines = lines;
        this.events = events;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public Trip schedule(String trainNumber, String lineCode, Instant departure, boolean reverse) {
        LineInfo line = openLine(lineCode);
        List<String> route = line.route(reverse);

        return tx.execute(status -> {
            requireStillOpen(line.code());
            Train train = trains.lockByNumber(trainNumber)
                    .orElseThrow(() -> NotFoundException.of("Train", trainNumber));
            // line.code() as returned by line-service (the owner of lines), not the caller's input
            Trip trip = trips.save(new Trip(train, line.code(), route, departure));
            events.scheduled(trip);
            return trip;
        });
    }

    /** Line-service's answer, checked before any transaction: does the line exist, and is it open? */
    private LineInfo openLine(String lineCode) {
        LineInfo line = lines.findLine(lineCode)
                .orElseThrow(() -> new InvalidReferenceException("Line " + lineCode + " does not exist"));
        if (!line.acceptsTraffic()) {
            throw rejected(lineCode, line.state());
        }
        return line;
    }

    /** Inside the transaction, under a shared lock: has the line been closed since line-service answered? */
    private void requireStillOpen(String lineCode) {
        lineStates.registerIfUnknown(lineCode);
        LineAvailability known = lineStates.lockForBooking(lineCode).orElseThrow();
        if (!known.acceptsTraffic()) {
            throw rejected(lineCode, known.getState());
        }
    }

    private static BusinessRuleViolationException rejected(String lineCode, Object state) {
        return new BusinessRuleViolationException("Line " + lineCode + " is " + state + " and does not accept new trips");
    }
}
