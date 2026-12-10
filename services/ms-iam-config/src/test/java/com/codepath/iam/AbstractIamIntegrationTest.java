package com.codepath.iam;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class AbstractIamIntegrationTest {

    protected static final String GATEWAY_SECRET = "test_gateway_secret_value";
    protected static final String TOTP_AES_KEY = Base64.getEncoder()
            .encodeToString("0123456789ABCDEF0123456789ABCDEF".getBytes(StandardCharsets.UTF_8));
    protected static final String INITIAL_ADMIN_PASSWORD = "InitialAdmin#2026Secure";
    protected static final String BREAK_GLASS_SECRET = "test_break_glass_secret_value";

    @ServiceConnection
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    private static final Path KEY_DIR = initRsaPemKeys();

    static {
        postgres.start();
        redis.start();
    }

    @MockitoBean
    RabbitTemplate rabbitTemplate;

    @MockitoBean
    JavaMailSender javaMailSender;

    @DynamicPropertySource
    static void overrideProps(DynamicPropertyRegistry registry) {
        registry.add("management.health.mail.enabled", () -> "false");
        registry.add("management.health.rabbit.enabled", () -> "false");
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
        registry.add("app.security.gateway-internal-secret", () -> GATEWAY_SECRET);
        registry.add("app.security.totp-encryption-key", () -> TOTP_AES_KEY);
        registry.add("app.security.break-glass-secret", () -> BREAK_GLASS_SECRET);
        registry.add("app.security.jwt-private-key-path", () -> KEY_DIR.resolve("jwt-private.pem").toString());
        registry.add("app.security.jwt-public-key-path", () -> KEY_DIR.resolve("jwt-public.pem").toString());
        registry.add("app.bootstrap.initial-admin.enabled", () -> "true");
        registry.add("app.bootstrap.initial-admin.username", () -> "rootadmin");
        registry.add("app.bootstrap.initial-admin.email", () -> "rootadmin@codepath.local");
        registry.add("app.bootstrap.initial-admin.password", () -> INITIAL_ADMIN_PASSWORD);
    }

    private static Path initRsaPemKeys() {
        try {
            Path dir = Files.createTempDirectory("codepath-iam-test-keys-");
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(2048);
            KeyPair kp = kpg.generateKeyPair();
            writePem(dir.resolve("jwt-private.pem"), "PRIVATE KEY", kp.getPrivate().getEncoded());
            writePem(dir.resolve("jwt-public.pem"), "PUBLIC KEY", kp.getPublic().getEncoded());
            return dir;
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudieron generar claves RSA PEM de prueba", ex);
        }
    }

    private static void writePem(Path path, String type, byte[] der) throws Exception {
        String b64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8)).encodeToString(der);
        Files.writeString(path, "-----BEGIN " + type + "-----\n" + b64 + "\n-----END " + type + "-----\n", StandardCharsets.UTF_8);
    }
}
