package dev.dylan.lb.algorithm;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Factory that exposes the active algorithm as a Spring bean.
 *-
 * The algorithm is configurable via application.yml without recompiling:
 *-
 *   lb:
 *     algorithm: round-robin          # default
 *     # algorithm: weighted-round-robin
 *     # algorithm: least-connections
 *-
 * ProxyRouter injects LoadBalancingAlgorithm and does not know which
 * implementation is active. This is the Strategy Pattern in action:
 * switching algorithms is just changing one line in yml.
 */
@Slf4j
@Configuration
public class AlgorithmFactory {

    @Bean
    public LoadBalancingAlgorithm loadBalancingAlgorithm(
            @Value("${lb.algorithm:round-robin}") String algorithmName,
            RoundRobinAlgorithm roundRobin,
            WeightedRoundRobinAlgorithm weightedRoundRobin,
            LeastConnectionsAlgorithm leastConnections
    ) {
        LoadBalancingAlgorithm selected = switch (algorithmName) {
            case "round-robin"          -> roundRobin;
            case "weighted-round-robin" -> weightedRoundRobin;
            case "least-connections"    -> leastConnections;
            default -> {
                log.warn("[AlgorithmFactory] Algorithm '{}' unknow — using round-robin", algorithmName);
                yield roundRobin;
            }
        };

        log.info("[AlgorithmFactory] Active Algorithm : {}", selected.name());
        return selected;
    }
}