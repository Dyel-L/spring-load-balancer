package dev.dylan.lb.model;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

public sealed interface ServiceInstance

        permits ServiceInstance.Active, ServiceInstance.Draining, ServiceInstance.Unhealthy {

    // --- Common contract for all states ---

    String id();
    String host();
    int port();
    int weight();
    Instant registeredAt();
    AtomicInteger activeConnections();

    default String url() {
        return "http://" + host() + ":" + port();
    }

    default String healthCheckUrl() {
        return url() + "/actuator/health";
    }

    // --- States as Records ---

    /**
     * Active instance: receives traffic normally.
     * weight: relative share of traffic (used by Weighted Round Robin).
     * activeConnections: thread-safe counter of open connections (Least Connections).
     */
    record Active(
            String id,
            String host,
            int port,
            int weight,
            Instant registeredAt,
            AtomicInteger activeConnections
    ) implements ServiceInstance {

        // Compact constructor with validations
        public Active {
            if (id == null || id.isBlank())        throw new IllegalArgumentException("id cannot be blank");
            if (host == null || host.isBlank())    throw new IllegalArgumentException("host cannot be blank");
            if (port < 1 || port > 65535)          throw new IllegalArgumentException("invalid port: " + port);
            if (weight < 1)                        throw new IllegalArgumentException("weight must be >= 1");
        }

        /** Shortcut to create an instance with default settings. */
        public static Active of(String id, String host, int port) {
            return new Active(id, host, port, 1, Instant.now(), new AtomicInteger(0));
        }

        public static Active of(String id, String host, int port, int weight) {
            return new Active(id, host, port, weight, Instant.now(), new AtomicInteger(0));
        }
    }

    /**
     * Draining instance: does not receive new requests,
     * but finishes already-open connections.
     * startedAt: when draining started (for timeout handling).
     */
    record Draining(
            String id,
            String host,
            int port,
            int weight,
            Instant registeredAt,
            AtomicInteger activeConnections,
            Instant startedAt
    ) implements ServiceInstance {}

    /**
     * Unhealthy instance: removed from the pool.
     * failureCount: number of consecutive failures detected.
     * lastFailureAt: timestamp of the last failure (for backoff).
     */
    record Unhealthy(
            String id,
            String host,
            int port,
            int weight,
            Instant registeredAt,
            AtomicInteger activeConnections,
            int failureCount,
            Instant lastFailureAt
    ) implements ServiceInstance {}

    // --- State transitions (immutable - return new records) ---

    /** Active -> Draining */
    default Draining startDraining() {
        return new Draining(id(), host(), port(), weight(), registeredAt(), activeConnections(), Instant.now());
    }

    /** Any state -> Unhealthy (increments failures). */
    default Unhealthy markUnhealthy() {
        int failures = (this instanceof Unhealthy u) ? u.failureCount() + 1 : 1;
        return new Unhealthy(id(), host(), port(), weight(), registeredAt(), activeConnections(), failures, Instant.now());
    }

    /** Any state -> Active (recovery). */
    default Active recover() {
        return new Active(id(), host(), port(), weight(), registeredAt(), new AtomicInteger(0));
    }

    // --- Human-readable status helpers (useful for logs and metrics) ---

    default String statusLabel() {
        return switch (this) {
            case Active ignored    -> "ACTIVE";
            case Draining ignored  -> "DRAINING";
            case Unhealthy u       -> "UNHEALTHY(failures=" + u.failureCount() + ")";
        };
    }

    default boolean isAvailable() {
        return this instanceof Active;
    }
}
