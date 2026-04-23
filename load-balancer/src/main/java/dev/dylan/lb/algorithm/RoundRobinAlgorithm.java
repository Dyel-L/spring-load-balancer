package dev.dylan.lb.algorithm;

import dev.dylan.lb.model.ServiceInstance;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Component
public final class RoundRobinAlgorithm implements LoadBalancingAlgorithm {

    // Global request counter - grows indefinitely (no reset).
    // This is intentional: it avoids race conditions from two threads
    // resetting the counter at the same time. Modulo handles wrap-around.
    private final AtomicInteger counter = new AtomicInteger(0);

    @Override
    public Optional<ServiceInstance.Active> select(List<ServiceInstance.Active> instances) {
        if (instances.isEmpty()) {
            log.warn("[RoundRobin] Nenhuma instância ativa disponível");
            return Optional.empty();
        }

        // getAndIncrement() returns current value and increments atomically.
        // Math.abs() protects against int overflow (after ~2 billion requests).
        int index = Math.abs(counter.getAndIncrement()) % instances.size();
        var selected = instances.get(index);

        log.debug("[RoundRobin] Selecionada: {} (índice {}/{})",
                selected.url(), index, instances.size());

        return Optional.of(selected);
    }

    @Override
    public String name() {
        return "round-robin";
    }
}
