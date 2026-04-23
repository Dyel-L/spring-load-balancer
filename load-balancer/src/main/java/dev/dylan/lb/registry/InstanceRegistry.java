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
 * Registro central de todas as instâncias de serviço.
 * Responsabilidades:
 *   - Armazenar instâncias (register/deregister)
 *   - Responder quais estão disponíveis para receber tráfego
 *   - Aplicar transições de estado (active → unhealthy → active)
 * Thread-safety:
 *   ConcurrentHashMap garante operações atômicas por chave.
 *   As instâncias são records imutáveis — a "mutação" é trocar
 *   a referência no map, nunca alterar o objeto em si.
 *   Isso elimina race conditions sem precisar de synchronized.
 * Por que não uma lista (como CopyOnWriteArrayList)?
 *   Lookup por ID em uma lista é O(n). No ConcurrentHashMap é O(1).
 *   Em um load balancer com centenas de instâncias e milhares de
 *   requisições/segundo, essa diferença importa.
 */
@Slf4j
@Component
public class InstanceRegistry {

    // Mapa: instanceId → estado atual da instância
    private final Map<String, ServiceInstance> instances = new ConcurrentHashMap<>();

    // -------------------------------------------------------------------------
    // Registro e remoção
    // -------------------------------------------------------------------------

    /**
     * Registra uma nova instância no pool.
     * Se o ID já existir, ignora (idempotente — seguro para retry).
     */
    public void register(RegistrationRequest request) {
        instances.computeIfAbsent(request.id(), id -> {
            var instance = request.toInstance();
            log.info("[Registry] Instância registrada: {} → {}", id, instance.url());
            return instance;
        });
    }

    /**
     * Remove uma instância do pool imediatamente.
     * Usado quando a instância se desregistra voluntariamente (shutdown gracioso).
     */
    public void deregister(String instanceId) {
        var removed = instances.remove(instanceId);
        if (removed != null) {
            log.info("[Registry] Instância removida: {} (era {})", instanceId, removed.statusLabel());
        }
    }

    // -------------------------------------------------------------------------
    // Transições de estado (chamadas pelo HealthChecker)
    // -------------------------------------------------------------------------

    /**
     * Marca uma instância como não saudável.
     * Usa compute() para garantir que a leitura e escrita sejam atômicas.
     *
     * Se atingir 3 falhas consecutivas, faz draining antes de remover
     * (permite que conexões abertas terminem).
     */
    public void markUnhealthy(String instanceId) {
        instances.compute(instanceId, (id, current) -> {
            if (current == null) return null;

            var unhealthy = current.markUnhealthy();
            log.warn("[Registry] {} → {}", id, unhealthy.statusLabel());

            // Após 3 falhas consecutivas, inicia draining
            if (unhealthy.failureCount() >= 3) {
                log.error("[Registry] {} atingiu 3 falhas — iniciando draining", id);
                return unhealthy.startDraining();
            }

            return unhealthy;
        });
    }

    /**
     * Marca uma instância como saudável (recuperação após falha).
     * Reseta o contador de falhas e volta ao pool ativo.
     */
    public void markHealthy(String instanceId) {
        instances.compute(instanceId, (id, current) -> {
            if (current == null) return null;
            if (current instanceof ServiceInstance.Active) return current; // já ativa, sem-op

            var recovered = current.recover();
            log.info("[Registry] {} recuperada → ACTIVE", id);
            return recovered;
        });
    }

    // -------------------------------------------------------------------------
    // Consultas (chamadas pelo algoritmo de balanceamento)
    // -------------------------------------------------------------------------

    /**
     * Retorna apenas as instâncias ATIVAS — o que o algoritmo consume.
     *
     * Usa pattern matching do Java 21+ no instanceof para filtrar
     * pelo tipo concreto do sealed interface, sem cast manual.
     */
    public List<ServiceInstance.Active> getActiveInstances() {
        return instances.values().stream()
                .filter(i -> i instanceof ServiceInstance.Active)
                .map(i -> (ServiceInstance.Active) i)
                .toList(); // List imutável — Java 16+
    }

    /**
     * Retorna todas as instâncias (todos os estados).
     * Usado pelo endpoint de administração e pelo dashboard.
     */
    public List<ServiceInstance> getAllInstances() {
        return List.copyOf(instances.values());
    }

    /**
     * Busca uma instância específica por ID.
     * Optional comunica explicitamente que pode não existir.
     */
    public Optional<ServiceInstance> findById(String instanceId) {
        return Optional.ofNullable(instances.get(instanceId));
    }

    /**
     * Snapshot de métricas — usado pelo Actuator e Prometheus.
     *
     * Switch expression com pattern matching (Java 21+):
     * o compilador exige que todos os subtipos do sealed
     * interface sejam tratados — impossível esquecer um caso.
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
    // RegistryStats como record aninhado
    // -------------------------------------------------------------------------

    /**
     * Snapshot imutável das contagens do registry.
     * Record: zero boilerplate, serialização JSON automática pelo Jackson.
     */
    public record RegistryStats(
            int active,
            int draining,
            int unhealthy,
            int total
    ) {}
}