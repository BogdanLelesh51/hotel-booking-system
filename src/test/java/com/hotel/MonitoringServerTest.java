package com.hotel;

import com.hotel.monitoring.MonitoringServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MonitoringServerTest {

    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> request(String base, String path, String method) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void shouldExposeRealMetricsAndHandleSuccessfulConflictingAndInvalidBookings() throws Exception {
        try (MonitoringServer server = new MonitoringServer(0)) {
            server.start();
            String base = "http://127.0.0.1:" + server.getPort();
            assertEquals(200, request(base, "/", "GET").statusCode());
            assertEquals(200, request(base, "/health", "GET").statusCode());
            assertTrue(request(base, "/metrics", "GET").body().contains("application_operations_total 0.0"));
            assertEquals(405, request(base, "/demo/success", "GET").statusCode());
            assertEquals(404, request(base, "/demo/missing", "POST").statusCode());
            assertEquals(400, request(base, "/demo/conflict", "POST").statusCode());
            assertEquals(201, request(base, "/demo/success", "POST").statusCode());
            assertEquals(409, request(base, "/demo/conflict", "POST").statusCode());
            assertEquals(400, request(base, "/demo/error", "POST").statusCode());
            String metrics = request(base, "/metrics", "GET").body();
            assertTrue(metrics.contains("application_operations_total 3.0"));
            assertTrue(metrics.contains("application_operations_success_total 1.0"));
            assertTrue(metrics.contains("application_operations_error_total 2.0"));
            assertTrue(metrics.contains("hotel_booking_conflicts_total 1.0"));
            assertTrue(metrics.contains("hotel_bookings_total{outcome=\"error\"} 1.0"));
            assertTrue(metrics.contains("hotel_booking_duration_seconds_count 3"));
        }
    }
}
