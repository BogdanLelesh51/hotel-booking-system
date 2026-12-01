package com.hotel.monitoring;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.concurrent.TimeUnit;

public class BookingMetrics {

    private final Counter operations;
    private final Counter successes;
    private final Counter errors;
    private final Counter conflicts;
    private final Counter booked;
    private final Counter rejected;
    private final Counter failed;
    private final Timer duration;

    public BookingMetrics(MeterRegistry registry) {
        operations = registry.counter("application.operations");
        successes = registry.counter("application.operations.success");
        errors = registry.counter("application.operations.error");
        conflicts = registry.counter("hotel.booking.conflicts");
        booked = registry.counter("hotel.bookings", "outcome", "success");
        rejected = registry.counter("hotel.bookings", "outcome", "conflict");
        failed = registry.counter("hotel.bookings", "outcome", "error");
        duration = registry.timer("hotel.booking.duration");
    }

    public void attempt() {
        operations.increment();
    }

    public void success() {
        successes.increment();
        booked.increment();
    }

    public void conflict() {
        errors.increment();
        conflicts.increment();
        rejected.increment();
    }

    public void error() {
        errors.increment();
        failed.increment();
    }

    public void duration(long nanos) {
        duration.record(nanos, TimeUnit.NANOSECONDS);
    }
}
