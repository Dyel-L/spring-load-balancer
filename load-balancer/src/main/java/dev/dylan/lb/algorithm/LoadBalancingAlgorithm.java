package dev.dylan.lb.algorithm;

import dev.dylan.lb.model.ServiceInstance;

import java.util.List;
import java.util.Optional;

public sealed interface LoadBalancingAlgorithm permits RoundRobinAlgorithm, WeightedRoundRobinAlgorithm, LeastConnectionsAlgorithm {

    /**
     * Selects the next instance to receive a request.
     *
     * @param instances list of ACTIVE instances at call time
     * @return selected instance, or empty if the list is empty
     */
    Optional<ServiceInstance.Active> select(List<ServiceInstance.Active> instances);

    /**
     * Human-readable algorithm name - used in logs and metrics.
     */
    String name();
}
