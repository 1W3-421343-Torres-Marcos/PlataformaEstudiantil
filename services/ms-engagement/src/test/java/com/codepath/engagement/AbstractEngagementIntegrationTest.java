package com.codepath.engagement;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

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

    static {
        postgres.start();
        rabbitmq.start();
        redis.start();
        provisionIsolatedDatabases();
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

        registry.add("app.security.gateway-internal-secret", () -> GATEWAY_SECRET);
        registry.add("app.surveys.anon-batch-size", () -> "2");
        registry.add("app.surveys.anon-receive-timeout-ms", () -> "400");
        registry.add("management.health.mail.enabled", () -> "false");
    }
}
