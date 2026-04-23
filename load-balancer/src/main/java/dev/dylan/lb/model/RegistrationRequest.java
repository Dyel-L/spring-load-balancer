package dev.dylan.lb.model;

public record RegistrationRequest(
        String id,
        String host,
        int port,
        int weight
) {
    public RegistrationRequest {
        if (weight <= 0) weight = 1;
    }

    public ServiceInstance.Active toInstance() {
        return ServiceInstance.Active.of(id, host, port, weight);
    }
}
