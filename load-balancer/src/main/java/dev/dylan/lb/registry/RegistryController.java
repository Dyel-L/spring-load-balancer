package dev.dylan.lb.registry;

import dev.dylan.lb.model.RegistrationRequest;
import dev.dylan.lb.model.ServiceInstance;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/registry")
@RequiredArgsConstructor
public class RegistryController {

    private final InstanceRegistry registry;

    @PostMapping("/register")
    public ResponseEntity<Map<String, String>> register(@RequestBody RegistrationRequest request) {
        registry.register(request);
        return ResponseEntity.ok(Map.of(
                "status", "registered",
                "id", request.id(),
                "url", "http://" + request.host() + ":" + request.port()
        ));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deregister(@PathVariable String id) {
        registry.deregister(id);
        return ResponseEntity.ok(Map.of("status", "deregistered", "id", id));
    }

    @GetMapping("/instances")
    public List<ServiceInstance> listAll() {
        return registry.getAllInstances();
    }

    @GetMapping("/instances/active")
    public List<ServiceInstance.Active> listActive() {
        return registry.getActiveInstances();
    }

    @GetMapping("/stats")
    public InstanceRegistry.RegistryStats stats() {
        return registry.stats();
    }
}