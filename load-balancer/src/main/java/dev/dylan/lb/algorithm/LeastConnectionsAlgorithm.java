package dev.dylan.lb.algorithm;

import dev.dylan.lb.model.ServiceInstance;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Least Connections: sends each request to the instance with
 * the FEWEST active connections at that moment.
 *-
 * It is the smartest of the three algorithms: if an instance is
 * processing slow requests (e.g., heavy database queries),
 * it naturally accumulates open connections and receives less new traffic.
 *-
 * Scenario where Round Robin fails and Least Connections shines:
 *   - Instance A: processes requests in 100ms -> accumulates few connections
 *   - Instance B: processes requests in 2s   -> accumulates many connections
 *   Round Robin distributes 50/50. Least Connections detects that B is
 *   overloaded and automatically routes more traffic to A.
 *-
 * How it works:
 *   1. Before forwarding: increments activeConnections for the selected instance
 *   2. After response: decrements activeConnections (in ProxyRouter)
 *   The counter is stored in ServiceInstance.Active as AtomicInteger -
 *   the only "mutation" allowed in immutable records.
 *-
 * Thread safety:
 *   There is no global lock. Two threads may read the same minimum and
 *   select the same instance simultaneously - this is acceptable.
 *   AtomicInteger ensures increments/decrements are not lost;
 *   only the "minimum selection" can have slight inaccuracy under
 *   extreme load. For educational usage and most real-world cases,
 *   this trade-off is correct.
 *-
 * Weighted variant (Weighted Least Connections):
 *   score = activeConnections / weight
 *   More powerful instances (higher weight) tolerate more connections
 *   before being deprioritized.
 */
@Slf4j
@Component
public final class LeastConnectionsAlgorithm implements LoadBalancingAlgorithm {

    @Override
    public Optional<ServiceInstance.Active> select(List<ServiceInstance.Active> instances) {
        if (instances.isEmpty()) {
            log.warn("[LeastConnections] Nenhuma instância ativa disponível");
            return Optional.empty();
        }

        var selected = instances.stream()
                .min(Comparator.comparingDouble(this::score))
                .orElseThrow(); // safe: isEmpty() already handled above

        // Increment BEFORE returning - ProxyRouter decrements after the response
        selected.activeConnections().incrementAndGet();

        log.debug("[LeastConnections] Selecionada: {} (conns={}, score={})",
                selected.url(),
                selected.activeConnections().get(),
                score(selected));

        return Optional.of(selected);
    }

    /**
     * Load score: active connections weighted by instance weight.
     *-
     * An instance with weight=2 can hold twice as many connections as one
     * with weight=1 before being deprioritized - proportional to capacity.
     */
    private double score(ServiceInstance.Active instance) {
        return (double) instance.activeConnections().get() / instance.weight();
    }

    @Override
    public String name() {
        return "least-connections";
    }
}
