package dev.dylan.service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;
import java.net.UnknownHostException;

@SpringBootApplication
public class SampleServiceApplication {

    static void main(String[] args) {
        SpringApplication.run(SampleServiceApplication.class, args);
    }
}

/**
 * Endpoint simples para demonstrar que o load balancer está distribuindo.
 * Retorna o hostname e porta — assim você vê qual instância respondeu.
 */
@RestController
class HelloController {

    @GetMapping("/hello")
    public Response hello() throws UnknownHostException {
        var port = System.getProperty("server.port", "?");
        var host = InetAddress.getLocalHost().getHostName();
        return new Response("Olá do " + host + ":" + port, host, port);
    }

    record Response(String message, String host, String port) {}
}
