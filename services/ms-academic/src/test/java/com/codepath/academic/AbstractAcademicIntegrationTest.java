package com.codepath.academic;

import com.sun.net.httpserver.HttpServer;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicBoolean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class AbstractAcademicIntegrationTest {

    protected static final String GATEWAY_SECRET = "test_gateway_secret_value";

    protected static final AtomicBoolean AI_CALIBRATION_APPROVED = new AtomicBoolean(false);
    protected static final AtomicBoolean AI_PENDING_DEFERRED = new AtomicBoolean(true);
    protected static final AtomicBoolean GAMIFICATION_GRADES_CONFIRMED = new AtomicBoolean(false);

    @ServiceConnection
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    private static final HttpServer HOOKS_MOCK_SERVER = startMockHooksServer();

    static {
        postgres.start();
        redis.start();
    }

    @MockitoBean
    RabbitTemplate rabbitTemplate;

    @DynamicPropertySource
    static void overrideProps(DynamicPropertyRegistry registry) {
        String baseUrl = "http://127.0.0.1:" + HOOKS_MOCK_SERVER.getAddress().getPort();
        registry.add("management.health.rabbit.enabled", () -> "false");
        registry.add("spring.rabbitmq.listener.simple.auto-startup", () -> "false");
        registry.add("spring.rabbitmq.dynamic", () -> "false");
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
        registry.add("app.security.gateway-internal-secret", () -> GATEWAY_SECRET);
        registry.add("app.clients.ms-ai-base-url", () -> baseUrl);
        registry.add("app.clients.ms-gamification-base-url", () -> baseUrl);
        registry.add("app.judge0.base-url", () -> baseUrl + "/judge0");
    }

    private static HttpServer startMockHooksServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/v1/ai/internal/courses/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String json;
                if (path.endsWith("/calibration-status")) {
                    json = "{\"approved\":" + AI_CALIBRATION_APPROVED.get() + "}";
                } else if (path.endsWith("/deferred-scores/pending")) {
                    boolean pending = AI_PENDING_DEFERRED.get();
                    json = "{\"hasPending\":" + pending + ",\"pendingCount\":" + (pending ? 1 : 0) + "}";
                } else {
                    json = "{}";
                }
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.createContext("/api/v1/ai/internal/generator/challenge", exchange -> {
                String json = """
                        {"generationId":"gen-test-1","title":"Practica LLM: Pilas","statement":"Calcula el resultado de 42.","difficulty":"EASY","language":"python","starterCode":"print(0)","testInput":"","expectedOutput":"42","hints":["Revisa la salida esperada."],"modelUsed":"mock/generator","modelVersion":"1.0","antiLeakApplied":false}
                        """;
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.createContext("/api/v1/gamification/internal/courses/", exchange -> {
                String json = "{\"confirmed\":" + GAMIFICATION_GRADES_CONFIRMED.get() + "}";
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.createContext("/judge0/submissions", exchange -> {
                String reqBody;
                try (InputStream is = exchange.getRequestBody()) {
                    reqBody = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                }
                boolean isPassing = reqBody.contains(Base64.getEncoder().encodeToString("print(42)".getBytes(StandardCharsets.UTF_8)));
                String stdoutB64 = Base64.getEncoder().encodeToString((isPassing ? "42\n" : "0\n").getBytes(StandardCharsets.UTF_8));
                String json = isPassing
                        ? "{\"stdout\":\"" + stdoutB64 + "\",\"time\":\"0.012\",\"memory\":3100,\"status\":{\"id\":3,\"description\":\"Accepted\"}}"
                        : "{\"stdout\":\"" + stdoutB64 + "\",\"time\":\"0.011\",\"memory\":3000,\"status\":{\"id\":4,\"description\":\"Wrong Answer\"}}";
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.start();
            return server;
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo iniciar HttpServer mock para hooks de ms-ai/ms-gamification", ex);
        }
    }
}
