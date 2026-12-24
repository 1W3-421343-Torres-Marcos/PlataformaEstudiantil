package com.codepath.engagement;

import com.sun.net.httpserver.HttpServer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicReference;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class AbstractEngagementIntegrationTest {

    protected static final String GATEWAY_SECRET = "test_gateway_secret_value";

    @MockitoBean
    protected JavaMailSender javaMailSender;

    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("postgres")
            .withUsername("codepath_root")
            .withPassword("root_test_pass");

    static final RabbitMQContainer rabbitmq = new RabbitMQContainer("rabbitmq:3.13-alpine");

    static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    static final MongoDBContainer mongo = new MongoDBContainer("mongo:7");

    protected static final AtomicReference<MockModerationResponse> MOCK_MODERATION_RESPONSE =
            new AtomicReference<>(new MockModerationResponse(200,
                    "{\"allowed\":true,\"severity\":\"NONE\",\"categories\":[],\"userMessageKey\":\"moderation.allowed\"}"));
    protected static final AtomicReference<String> LAST_MODERATION_BODY = new AtomicReference<>("");
    protected static final AtomicReference<String> LAST_MODERATION_SECRET = new AtomicReference<>("");

    static final HttpServer mockAiServer = startMockAiServer();

    static {
        postgres.start();
        rabbitmq.start();
        redis.start();
        mongo.start();
        provisionIsolatedDatabases();
    }

    private static HttpServer startMockAiServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/v1/ai/internal/moderate", exchange -> {
                byte[] reqBytes = exchange.getRequestBody().readAllBytes();
                LAST_MODERATION_BODY.set(new String(reqBytes, StandardCharsets.UTF_8));
                String secret = exchange.getRequestHeaders().getFirst("X-Gateway-Secret");
                LAST_MODERATION_SECRET.set(secret != null ? secret : "");
                MockModerationResponse res = MOCK_MODERATION_RESPONSE.get();
                byte[] bodyBytes = res.jsonBody().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(res.status(), bodyBytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bodyBytes);
                }
            });
            server.createContext("/api/v1/ai/internal/rag/ask", exchange -> {
                exchange.getRequestBody().readAllBytes();
                String ragJson = "{\"answer\":\"Revisa la propiedad de cola de prioridad en Dijkstra.\",\"citations\":[{\"documentId\":\"doc-1\",\"documentTitle\":\"Guia Grafos\",\"chunkIndex\":0,\"score\":0.91}]}";
                byte[] bodyBytes = ragJson.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bodyBytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bodyBytes);
                }
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo iniciar mock HTTP de ms-ai", ex);
        }
    }

    protected record MockModerationResponse(int status, String jsonBody) {
    }

    protected static void resetMockModeration() {
        MOCK_MODERATION_RESPONSE.set(new MockModerationResponse(200,
                "{\"allowed\":true,\"severity\":\"NONE\",\"categories\":[],\"userMessageKey\":\"moderation.allowed\"}"));
        LAST_MODERATION_BODY.set("");
        LAST_MODERATION_SECRET.set("");
    }

    private static void provisionIsolatedDatabases() {
        try (Connection conn = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             Statement st = conn.createStatement()) {
            st.execute("CREATE ROLE engagement_user WITH LOGIN PASSWORD 'eng_test_pass'");
            st.execute("CREATE DATABASE db_engagement OWNER engagement_user");
            st.execute("REVOKE ALL ON DATABASE db_engagement FROM PUBLIC");

            st.execute("CREATE ROLE surveys_anon_user WITH LOGIN PASSWORD 'anon_test_pass'");
            st.execute("CREATE DATABASE db_surveys_anon OWNER surveys_anon_user");
            st.execute("REVOKE ALL ON DATABASE db_surveys_anon FROM PUBLIC");
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudieron aprovisionar las BDs aisladas para test", ex);
        }
    }

    protected static String jdbcUrlFor(String dbName) {
        return "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/" + dbName;
    }

    @DynamicPropertySource
    static void overrideProps(DynamicPropertyRegistry registry) {
        registry.add("app.datasource.engagement.url", () -> jdbcUrlFor("db_engagement"));
        registry.add("app.datasource.engagement.username", () -> "engagement_user");
        registry.add("app.datasource.engagement.password", () -> "eng_test_pass");

        registry.add("app.datasource.surveys-anon.url", () -> jdbcUrlFor("db_surveys_anon"));
        registry.add("app.datasource.surveys-anon.username", () -> "surveys_anon_user");
        registry.add("app.datasource.surveys-anon.password", () -> "anon_test_pass");

        registry.add("spring.rabbitmq.host", rabbitmq::getHost);
        registry.add("spring.rabbitmq.port", rabbitmq::getAmqpPort);
        registry.add("spring.rabbitmq.username", rabbitmq::getAdminUsername);
        registry.add("spring.rabbitmq.password", rabbitmq::getAdminPassword);

        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");

        registry.add("spring.data.mongodb.uri", () -> mongo.getReplicaSetUrl("engagement_chat"));

        registry.add("app.security.gateway-internal-secret", () -> GATEWAY_SECRET);
        registry.add("app.clients.ai-base-url", () -> "http://127.0.0.1:" + mockAiServer.getAddress().getPort());
        registry.add("app.clients.ai-timeout-ms", () -> "2000");
        registry.add("app.moderation.enabled", () -> "true");
        registry.add("app.surveys.anon-batch-size", () -> "2");
        registry.add("app.surveys.anon-receive-timeout-ms", () -> "400");
        registry.add("management.health.mail.enabled", () -> "false");
    }
}
