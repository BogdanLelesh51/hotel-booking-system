package com.hotel.service;

import com.hotel.model.Booking;
import com.hotel.monitoring.BookingMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.hotel.repository.BookingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BookingService {
    // This comment intentionally exceeds the maximum permitted line length in the Checkstyle configuration to demonstrate an unsuccessful Jenkins pipeline execution.

    private static final Logger LOGGER = LoggerFactory.getLogger(BookingService.class);

    private final BookingRepository repository;

    private final BookingMetrics metrics;

    public BookingService(BookingRepository repository) {
        this(repository, new SimpleMeterRegistry());
    }

    public BookingService(BookingRepository repository, MeterRegistry registry) {
        this.repository = repository;
        this.metrics = new BookingMetrics(registry);
    }

    public synchronized void createBooking(Booking booking) {
        long started = System.nanoTime();
        metrics.attempt();
        try {
            validate(booking);
            LOGGER.info("Booking request received for room {}", booking.getRoom().getNumber());
            if (isOccupied(booking)) {
                metrics.conflict();
                LOGGER.warn("Room {} is already booked for the requested dates", booking.getRoom().getNumber());
                throw new RoomOccupiedException();
            }
            repository.save(booking);
            metrics.success();
            LOGGER.info("Booking created successfully: room {}, guest {}",
                    booking.getRoom().getNumber(), booking.getGuest().getName());
        } catch (RoomOccupiedException e) {
            throw e;
        } catch (RuntimeException e) {
            metrics.error();
            LOGGER.error("Booking operation failed", e);
            throw e;
        } finally {
            metrics.duration(System.nanoTime() - started);
        }
    }

    private void validate(Booking booking) {
        if (booking == null || booking.getRoom() == null || booking.getGuest() == null
                || booking.getStartDate() == null || booking.getEndDate() == null
                || !booking.getStartDate().isBefore(booking.getEndDate())) {
            throw new IllegalArgumentException("Booking, guest, room and a valid date range are required");
        }
    }

    private boolean isOccupied(Booking booking) {
        for (Booking existing : repository.findAll()) {
            boolean sameRoom = existing.getRoom().getNumber() == booking.getRoom().getNumber();
            boolean overlap = booking.getStartDate().isBefore(existing.getEndDate())
                    && booking.getEndDate().isAfter(existing.getStartDate());
            if (sameRoom && overlap) {
                return true;
            }
        }
        return false;
    }
}
