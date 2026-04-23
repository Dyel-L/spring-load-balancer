package dev.dylan.lb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Ponto de entrada do Load Balancer.
 *
 * @EnableScheduling ativa o HealthChecker (@Scheduled) que verificará
 * periodicamente se as instâncias registradas estão respondendo.
 */
@SpringBootApplication
@EnableScheduling
public class LoadBalancerApplication {
    static void main(String[] args) {
        SpringApplication.run(LoadBalancerApplication.class, args);
    }
}
