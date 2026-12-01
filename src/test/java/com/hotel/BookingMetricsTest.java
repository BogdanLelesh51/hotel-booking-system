package com.hotel;

import com.hotel.model.Booking;
import com.hotel.model.Guest;
import com.hotel.model.Room;
import com.hotel.repository.BookingRepository;
import com.hotel.repository.InMemoryBookingRepository;
import com.hotel.service.BookingService;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BookingMetricsTest {

    private Booking booking(int room) {
        return new Booking(1, new Guest(1, "Иван"), new Room(room, "Double"),
                LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 15));
    }

    @Test
    void shouldCountEveryAttemptAndSeparateOutcomesWithoutDoubleCounting() {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        try {
            BookingRepository repository = new InMemoryBookingRepository();
            BookingService service = new BookingService(repository, registry);
            service.createBooking(booking(101));
            service.createBooking(booking(102));
            assertThrows(IllegalStateException.class, () -> service.createBooking(booking(101)));
            assertThrows(IllegalArgumentException.class, () -> service.createBooking(null));
            assertEquals(4, registry.get("application.operations").counter().count());
            assertEquals(2, registry.get("application.operations.success").counter().count());
            assertEquals(2, registry.get("application.operations.error").counter().count());
            assertEquals(1, registry.get("hotel.booking.conflicts").counter().count());
            assertEquals(2, registry.get("hotel.bookings").tag("outcome", "success").counter().count());
            assertEquals(1, registry.get("hotel.bookings").tag("outcome", "conflict").counter().count());
            assertEquals(1, registry.get("hotel.bookings").tag("outcome", "error").counter().count());
            assertEquals(4, registry.get("hotel.booking.duration").timer().count());
            assertEquals(2, repository.findAll().size());
            assertTrue(registry.scrape().contains("application_operations_total 4.0"));
        } finally {
            registry.close();
        }
    }

    @Test
    void shouldCountRepositoryFailureAsErrorAndNotAsSuccess() {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        try {
            BookingRepository repository = new BookingRepository() {
                public void save(Booking booking) { throw new IllegalStateException("Storage unavailable"); }
                public List<Booking> findAll() { return List.of(); }
            };
            BookingService service = new BookingService(repository, registry);
            assertThrows(IllegalStateException.class, () -> service.createBooking(booking(101)));
            assertEquals(1, registry.get("application.operations.error").counter().count());
            assertEquals(0, registry.get("application.operations.success").counter().count());
            assertEquals(0, registry.get("hotel.booking.conflicts").counter().count());
        } finally {
            registry.close();
        }
    }
}
