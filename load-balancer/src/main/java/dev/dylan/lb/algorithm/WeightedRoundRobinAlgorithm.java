package dev.dylan.lb.algorithm;

import dev.dylan.lb.model.ServiceInstance;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Weighted Round Robin: distributes traffic proportionally to each instance's weight.
 *-
 * Example with 3 instances:
 *   Instance A -> weight 1  (receives ~20% of traffic)
 *   Instance B -> weight 2  (receives ~40% of traffic)
 *   Instance C -> weight 2  (receives ~40% of traffic)
 *-
 * Useful when instances have different capacities
 * (e.g., one VM with 4 cores vs another with 8 cores).
 *-
 * Implementation via "expanded list":
 *   Expands instances into a flat list based on weights:
 *   [A, B, B, C, C] -> Round Robin over this expanded list.
 *-
 *   This is the simplest and most understandable implementation.
 *   For very high weights (e.g., weight=1000), prefer the
 *   Smooth Weighted Round Robin algorithm (used by Nginx),
 *   which avoids the expanded list. For educational purposes,
 *   this version is ideal.
 *-
 * Thread safety:
 *   The expanded list is rebuilt on each call (instances change
 *   dynamically). AtomicInteger keeps the counter thread-safe.
 *   Rebuilding is O(n*w) and happens per request - acceptable for
 *   an educational project. In production, this should be cached
 *   with invalidation.
 */
@Slf4j
@Component
public final class WeightedRoundRobinAlgorithm implements LoadBalancingAlgorithm {

    private final AtomicInteger counter = new AtomicInteger(0);

    @Override
    public Optional<ServiceInstance.Active> select(List<ServiceInstance.Active> instances) {
        if (instances.isEmpty()) {
            log.warn("[WeightedRoundRobin] Nenhuma instância ativa disponível");
            return Optional.empty();
        }

        // Expand the list: each instance appears `weight` times
        var expanded = expand(instances);

        int index = Math.abs(counter.getAndIncrement()) % expanded.size();
        var selected = expanded.get(index);

        log.debug("[WeightedRoundRobin] Selecionada: {} (weight={}, índice {}/{})",
                selected.url(), selected.weight(), index, expanded.size());

        return Optional.of(selected);
    }

    /**
     * Builds the weight-expanded list.
     *-
     * [A(w=1), B(w=2), C(w=2)] -> [A, B, B, C, C]
     */
    private List<ServiceInstance.Active> expand(List<ServiceInstance.Active> instances) {
        var expanded = new ArrayList<ServiceInstance.Active>();
        for (var instance : instances) {
            for (int i = 0; i < instance.weight(); i++) {
                expanded.add(instance);
            }
        }
        return expanded;
    }

    @Override
    public String name() {
        return "weighted-round-robin";
    }
}
