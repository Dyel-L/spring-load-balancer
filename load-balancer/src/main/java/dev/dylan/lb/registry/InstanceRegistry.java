package dev.dylan.lb.registry;

import dev.dylan.lb.model.RegistrationRequest;
import dev.dylan.lb.model.ServiceInstance;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central registry of all service instances.
 * Responsibilities:
 *   - Store instances (register/deregister)
 *   - Indicate which instances are available to receive traffic
 *   - Apply state transitions (active -> unhealthy -> active)
 * Thread safety:
 *   ConcurrentHashMap guarantees atomic operations per key.
 *   Instances are immutable records - "mutation" means replacing
 *   the map reference, never changing the object itself.
 *   This eliminates race conditions without synchronized blocks.
 * Why not a list (such as CopyOnWriteArrayList)?
 *   ID lookup in a list is O(n). In ConcurrentHashMap, it is O(1).
 *   In a load balancer with hundreds of instances and thousands of
 *   requests per second, this difference matters.
 */
@Slf4j
@Component
public class InstanceRegistry {

    // Map: instanceId -> current instance state
    private final Map<String, ServiceInstance> instances = new ConcurrentHashMap<>();

    // -------------------------------------------------------------------------
    // Registration and removal
    // -------------------------------------------------------------------------

    /**
     * Registers a new instance in the pool.
     * If the ID already exists, it is ignored (idempotent - safe for retries).
     */
    public void register(RegistrationRequest request) {
        instances.computeIfAbsent(request.id(), id -> {
            var instance = request.toInstance();
            log.info("[Registry] Instance registered: {} -> {}", id, instance.url());
            return instance;
        });
    }

    /**
     * Removes an instance from the pool immediately.
     * Used when the instance voluntarily deregisters (graceful shutdown).
     */
    public void deregister(String instanceId) {
        var removed = instances.remove(instanceId);
        if (removed != null) {
            log.info("[Registry] Instance removed: {} (was {})", instanceId, removed.statusLabel());
        }
    }

    // -------------------------------------------------------------------------
    // State transitions (called by HealthChecker)
    // -------------------------------------------------------------------------

    /**
     * Marks an instance as unhealthy.
     * Uses compute() to ensure atomic read/write updates.
     *
     * If it reaches 3 consecutive failures, starts draining before removal
     * (allows open connections to finish).
     */
    public void markUnhealthy(String instanceId) {
        instances.compute(instanceId, (id, current) -> {
            if (current == null) return null;

            var unhealthy = current.markUnhealthy();
            log.warn("[Registry] {} -> {}", id, unhealthy.statusLabel());

            // After 3 consecutive failures, start draining
            if (unhealthy.failureCount() >= 3) {
                log.error("[Registry] {} reached 3 failures - starting draining", id);
                return unhealthy.startDraining();
            }

            return unhealthy;
        });
    }

    /**
     * Marks an instance as healthy (recovery after failure).
     * Resets the failure counter and returns it to the active pool.
     */
    public void markHealthy(String instanceId) {
        instances.compute(instanceId, (id, current) -> {
            if (current == null) return null;
            if (current instanceof ServiceInstance.Active) return current; // already active, no-op

            var recovered = current.recover();
            log.info("[Registry] {} recovered -> ACTIVE", id);
            return recovered;
        });
    }

    // -------------------------------------------------------------------------
    // Queries (called by the load-balancing algorithm)
    // -------------------------------------------------------------------------

    /**
     * Returns only ACTIVE instances - what the algorithm consumes.
     *
     * Uses Java 21+ pattern matching with instanceof to filter
     * by concrete sealed-interface type, without manual casts.
     */
    public List<ServiceInstance.Active> getActiveInstances() {
        return instances.values().stream()
                .filter(i -> i instanceof ServiceInstance.Active)
                .map(i -> (ServiceInstance.Active) i)
                .toList(); // Immutable List - Java 16+
    }

    /**
     * Returns all instances (all states).
     * Used by the admin endpoint and dashboard.
     */
    public List<ServiceInstance> getAllInstances() {
        return List.copyOf(instances.values());
    }

    /**
     * Finds a specific instance by ID.
     * Optional explicitly communicates that it may not exist.
     */
    public Optional<ServiceInstance> findById(String instanceId) {
        return Optional.ofNullable(instances.get(instanceId));
    }

    /**
     * Metrics snapshot - used by Actuator and Prometheus.
     *
     * Switch expression with pattern matching (Java 21+):
     * the compiler requires all sealed-interface subtypes
     * to be handled - making it impossible to miss a case.
     */
    public RegistryStats stats() {
        var all = instances.values();

        int active = 0, draining = 0, unhealthy = 0;
        for (var instance : all) {
            switch (instance) {
                case ServiceInstance.Active ignored    -> active++;
                case ServiceInstance.Draining ignored  -> draining++;
                case ServiceInstance.Unhealthy ignored -> unhealthy++;
            }
        }

        return new RegistryStats(active, draining, unhealthy, all.size());
    }

    // -------------------------------------------------------------------------
    // RegistryStats as a nested record
    // -------------------------------------------------------------------------

    /**
     * Immutable snapshot of registry counters.
     * Record: zero boilerplate, automatic JSON serialization by Jackson.
     */
    public record RegistryStats(
            int active,
            int draining,
            int unhealthy,
            int total
    ) {}
}