package com.hotel.monitoring;

import com.hotel.model.Booking;
import com.hotel.model.Guest;
import com.hotel.model.Room;
import com.hotel.repository.InMemoryBookingRepository;
import com.hotel.service.BookingService;
import com.hotel.service.RoomOccupiedException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MonitoringServer implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger(MonitoringServer.class);
    private final PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    private final BookingService service = new BookingService(new InMemoryBookingRepository(), registry);
    private final HttpServer server;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private int lastRoom = 100;
    private int bookingId;

    public MonitoringServer(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(executor);
        server.createContext("/metrics", exchange -> {
            if (allow(exchange, "GET")) {
                respond(exchange, 200, "text/plain; version=0.0.4; charset=utf-8", registry.scrape());
            }
        });
        server.createContext("/health", exchange -> {
            if (allow(exchange, "GET")) {
                respond(exchange, 200, "text/plain; charset=utf-8", "UP\n");
            }
        });
        server.createContext("/demo/", this::operate);
        server.createContext("/", exchange -> {
            if (!allow(exchange, "GET")) {
                return;
            }
            if (!"/".equals(exchange.getRequestURI().getPath())) {
                respond(exchange, 404, "text/plain", "Not found");
                return;
            }
            try (InputStream input = MonitoringServer.class.getResourceAsStream("/monitoring.html")) {
                respond(exchange, 200, "text/html; charset=utf-8",
                        new String(input.readAllBytes(), StandardCharsets.UTF_8));
            }
        });
    }

    public void start() {
        server.start();
        LOGGER.info("Hotel monitoring started: http://127.0.0.1:{}", getPort());
    }

    public int getPort() {
        return server.getAddress().getPort();
    }

    private void operate(HttpExchange exchange) throws IOException {
        if (!allow(exchange, "POST")) {
            return;
        }
        String path = exchange.getRequestURI().getPath();
        if (!path.equals("/demo/success") && !path.equals("/demo/conflict") && !path.equals("/demo/error")) {
            respond(exchange, 404, "text/plain", "Not found");
            return;
        }
        if (path.equals("/demo/conflict") && lastRoom == 100) {
            respond(exchange, 400, "text/plain; charset=utf-8", "Сначала создайте успешное бронирование.");
            return;
        }
        try {
            if (path.equals("/demo/error")) {
                service.createBooking(null);
            } else {
                int room = path.equals("/demo/success") ? ++lastRoom : lastRoom;
                service.createBooking(new Booking(++bookingId, new Guest(bookingId, "Гость " + bookingId),
                        new Room(room, "Double"), LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 15)));
            }
            respond(exchange, 201, "text/plain; charset=utf-8", "Бронирование создано. INFO, success +1.");
        } catch (RoomOccupiedException e) {
            respond(exchange, 409, "text/plain; charset=utf-8", "Номер занят. WARN, conflict +1, errors +1.");
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, "text/plain; charset=utf-8", "Некорректное бронирование. ERROR, errors +1.");
        } catch (RuntimeException e) {
            respond(exchange, 500, "text/plain; charset=utf-8", "Ошибка операции. Смотрите лог приложения.");
        }
    }

    private boolean allow(HttpExchange exchange, String method) throws IOException {
        if (method.equals(exchange.getRequestMethod())) {
            return true;
        }
        exchange.getResponseHeaders().set("Allow", method);
        respond(exchange, 405, "text/plain", "Method not allowed");
        return false;
    }

    private void respond(HttpExchange exchange, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(status, bytes.length);
        try (java.io.OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        } finally {
            exchange.close();
        }
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
        registry.close();
    }
}
