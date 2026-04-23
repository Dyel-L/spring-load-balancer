package dev.dylan.lb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point for the Load Balancer.
 *
 * @EnableScheduling enables HealthChecker (@Scheduled), which periodically
 * verifies whether registered instances are responding.
 */
@SpringBootApplication
@EnableScheduling
public class LoadBalancerApplication {
    static void main(String[] args) {
        SpringApplication.run(LoadBalancerApplication.class, args);
    }
}
