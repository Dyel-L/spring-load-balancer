package dev.dylan.lb.model;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

public sealed interface ServiceInstance

        permits ServiceInstance.Active, ServiceInstance.Draining, ServiceInstance.Unhealthy {

    // --- Contrato comum a todos os estados ---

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

    // --- Estados como Records ---

    /**
     * Instância ativa: recebe tráfego normalmente.
     * weight: quanto tráfego relativo recebe (usado no Weighted Round Robin).
     * activeConnections: contador thread-safe de conexões abertas (Least Connections).
     */
    record Active(
            String id,
            String host,
            int port,
            int weight,
            Instant registeredAt,
            AtomicInteger activeConnections
    ) implements ServiceInstance {

        // Construtor compacto com validações
        public Active {
            if (id == null || id.isBlank())        throw new IllegalArgumentException("id cannot be blank");
            if (host == null || host.isBlank())    throw new IllegalArgumentException("host cannot be blank");
            if (port < 1 || port > 65535)          throw new IllegalArgumentException("invalid port: " + port);
            if (weight < 1)                        throw new IllegalArgumentException("weight must be >= 1");
        }

        /** Atalho para criar uma instância com configurações padrão */
        public static Active of(String id, String host, int port) {
            return new Active(id, host, port, 1, Instant.now(), new AtomicInteger(0));
        }

        public static Active of(String id, String host, int port, int weight) {
            return new Active(id, host, port, weight, Instant.now(), new AtomicInteger(0));
        }
    }

    /**
     * Instância em draining: não recebe novas requisições,
     * mas termina as conexões que já estão abertas.
     * startedAt: quando o draining começou (para timeout).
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
     * Instância não saudável: removida do pool.
     * failureCount: quantas falhas consecutivas foram detectadas.
     * lastFailureAt: timestamp da última falha (para backoff).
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

    // --- Transições de estado (imutáveis — retornam novos records) ---

    /** Active → Draining */
    default Draining startDraining() {
        return new Draining(id(), host(), port(), weight(), registeredAt(), activeConnections(), Instant.now());
    }

    /** Qualquer estado → Unhealthy (incrementa falhas) */
    default Unhealthy markUnhealthy() {
        int failures = (this instanceof Unhealthy u) ? u.failureCount() + 1 : 1;
        return new Unhealthy(id(), host(), port(), weight(), registeredAt(), activeConnections(), failures, Instant.now());
    }

    /** Qualquer estado → Active (recuperação) */
    default Active recover() {
        return new Active(id(), host(), port(), weight(), registeredAt(), new AtomicInteger(0));
    }

    // --- Helpers de status legível (útil para logs e métricas) ---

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
