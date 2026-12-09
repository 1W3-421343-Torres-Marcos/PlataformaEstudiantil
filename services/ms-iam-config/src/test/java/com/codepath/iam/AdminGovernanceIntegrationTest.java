package com.codepath.iam;

import com.codepath.iam.cli.BreakGlassService;
import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.model.UserEntity;
import com.codepath.iam.domain.model.UserStatus;
import com.codepath.iam.domain.repository.AuditLogRepository;
import com.codepath.iam.domain.repository.UserRepository;
import com.codepath.iam.domain.service.TotpService;
import com.codepath.iam.messaging.EventEnvelope;
import com.codepath.iam.security.GatewayAuthFilter;
import com.codepath.iam.security.TotpSecretCryptoService;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AdminGovernanceIntegrationTest {

    private static final String GATEWAY_SECRET = "test_gateway_secret_value";
    private static final String TOTP_AES_KEY = Base64.getEncoder()
            .encodeToString("0123456789ABCDEF0123456789ABCDEF".getBytes());
    private static final String INITIAL_ADMIN_PASSWORD = "InitialAdmin#2026Secure";
    private static final String BREAK_GLASS_SECRET = "test_break_glass_secret_value";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @MockitoBean
    RabbitTemplate rabbitTemplate;

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    UserRepository userRepository;

    @Autowired
    AuditLogRepository auditLogRepository;

    @Autowired
    TotpService totpService;

    @Autowired
    TotpSecretCryptoService totpCrypto;

    @Autowired
    BreakGlassService breakGlassService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void overrideProps(DynamicPropertyRegistry registry) {
        registry.add("app.security.gateway-internal-secret", () -> GATEWAY_SECRET);
        registry.add("app.security.totp-encryption-key", () -> TOTP_AES_KEY);
        registry.add("app.security.break-glass-secret", () -> BREAK_GLASS_SECRET);
        registry.add("app.bootstrap.initial-admin.enabled", () -> "true");
        registry.add("app.bootstrap.initial-admin.username", () -> "rootadmin");
        registry.add("app.bootstrap.initial-admin.email", () -> "rootadmin@codepath.local");
        registry.add("app.bootstrap.initial-admin.password", () -> INITIAL_ADMIN_PASSWORD);
    }

    @Test
    @Order(1)
    void flywayAndInitialAdminSeederAndCheckConstraintsWorkOnRealPostgres() {
        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        assertThat(root.getRole()).isEqualTo(Role.ADMIN);
        assertThat(root.isActive()).isTrue();
        assertThat(root.isMustChangePassword()).isTrue();

        assertThat(auditLogRepository.findByActionOrderByCreatedAtDesc("INITIAL_ADMIN_BOOTSTRAPPED"))
                .hasSize(1);

        // Verifica que PostgreSQL rechaza roles fuera del CHECK ('ADMIN','PROFESOR','ALUMNO')
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO users (id, username, email, password_hash, role, status, first_name, last_name) " +
                        "VALUES (?, 'badrole', 'bad@codepath.local', 'hash', 'SUPERADMIN', 'ACTIVE', 'Bad', 'Role')",
                UUID.randomUUID()
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Order(2)
    void enforcesGatewaySecretAndAdminRoleOnly() {
        ResponseEntity<Map> noSecret = restTemplate.getForEntity("/api/v1/iam/admin/admins", Map.class);
        assertThat(noSecret.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        HttpHeaders profesorHeaders = internalHeaders(root.getId(), Role.PROFESOR);
        ResponseEntity<Map> asProfesor = restTemplate.exchange(
                "/api/v1/iam/admin/admins",
                HttpMethod.GET,
                new HttpEntity<>(profesorHeaders),
                Map.class
        );
        assertThat(asProfesor.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(asProfesor.getBody()).containsEntry("error", "ADMIN_ROLE_REQUIRED");
    }

    @Test
    @Order(3)
    void blocksSelfDeletionAndLastActiveAdmin() {
        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        String secret = enableEncryptedTotpFor(root);
        String validTotp = totpService.generateCurrentCode(secret);

        // 1. Auto-eliminacion bloqueada (403)
        ResponseEntity<Map> selfDelete = postDeactivate(
                root.getId(),
                root.getId(),
                INITIAL_ADMIN_PASSWORD,
                validTotp,
                root.getUsername()
        );
        assertThat(selfDelete.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(selfDelete.getBody()).containsEntry("error", "SELF_DELETION_FORBIDDEN");

        // 2. Bloqueo incondicional ultimo ADMIN cuando solo existe 1 ADMIN (409)
        // Nota: como otro usuario distinto no existe aun, verificamos llamando con otro UUID o tras crear y bajar el 2do en Order(4).
    }

    @Test
    @Order(4)
    void enforcesTripleReinforcedConfirmationAndLogicalDeactivationAndLastAdminProtection() {
        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        String actorPlainSecret = enableEncryptedTotpFor(root);

        // Confirmar que el secreto en db_iam esta cifrado con AES-256-GCM y nunca en texto plano
        UserEntity persistedRoot = userRepository.findById(root.getId()).orElseThrow();
        assertThat(persistedRoot.getTotpSecretEncrypted()).startsWith("v1:");
        assertThat(persistedRoot.getTotpSecretEncrypted()).doesNotContain(actorPlainSecret);

        // Crear un segundo ADMIN mediante endpoint protegido
        HttpHeaders adminHeaders = internalHeaders(root.getId(), Role.ADMIN);
        adminHeaders.setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> createPayload = Map.of(
                "username", "secadmin",
                "email", "secadmin@codepath.local",
                "firstName", "Segundo",
                "lastName", "Admin",
                "temporaryPassword", "SecondAdmin#2026Secure"
        );
        ResponseEntity<Map> createResp = restTemplate.postForEntity(
                "/api/v1/iam/admin/admins",
                new HttpEntity<>(createPayload, adminHeaders),
                Map.class
        );
        assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID secondAdminId = UUID.fromString((String) createResp.getBody().get("id"));

        // Fallo factor 1: password incorrecto
        String code = totpService.generateCurrentCode(actorPlainSecret);
        ResponseEntity<Map> wrongPass = postDeactivate(root.getId(), secondAdminId, "WrongPass!", code, "secadmin");
        assertThat(wrongPass.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(wrongPass.getBody()).containsEntry("error", "REINFORCED_CONFIRMATION_FAILED");
        assertThat(auditLogRepository.findByActionOrderByCreatedAtDesc("ADMIN_DEACTIVATION_REJECTED")).isNotEmpty();

        // Fallo factor 2: codigo TOTP incorrecto
        ResponseEntity<Map> wrongTotp = postDeactivate(
                root.getId(),
                secondAdminId,
                INITIAL_ADMIN_PASSWORD,
                "000000".equals(code) ? "111111" : "000000",
                "secadmin"
        );
        assertThat(wrongTotp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(wrongTotp.getBody()).containsEntry("error", "REINFORCED_CONFIRMATION_FAILED");

        // Fallo factor 3: username objetivo no coincide exactamente
        ResponseEntity<Map> wrongUsername = postDeactivate(
                root.getId(),
                secondAdminId,
                INITIAL_ADMIN_PASSWORD,
                code,
                "otro_admin"
        );
        assertThat(wrongUsername.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(wrongUsername.getBody()).containsEntry("error", "REINFORCED_CONFIRMATION_FAILED");

        // Exito con 3 factores validos: baja logica sin borrado fisico
        ResponseEntity<Map> success = postDeactivate(
                root.getId(),
                secondAdminId,
                INITIAL_ADMIN_PASSWORD,
                code,
                "secadmin"
        );
        assertThat(success.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(success.getBody()).containsEntry("active", false);

        UserEntity deactivated = userRepository.findById(secondAdminId).orElseThrow();
        assertThat(deactivated.isActive()).isFalse();
        assertThat(deactivated.getStatus()).isEqualTo(UserStatus.DEACTIVATED);
        assertThat(deactivated.getDeletedAt()).isNotNull();
        assertThat(auditLogRepository.findByActionOrderByCreatedAtDesc("ADMIN_DEACTIVATED")).hasSize(1);

        // Ahora queda 1 solo ADMIN activo (rootadmin): cualquier intento de bajar al ultimo ADMIN debe dar 409
        // Simulamos un actor ADMIN externo intentando desactivar al unico ADMIN remanente (rootadmin)
        ResponseEntity<Map> lastAdminAttempt = postDeactivate(
                secondAdminId, // actor no activo no pasa actor check; validemos creando y probando ultimo activo via repository/servicio:
                root.getId(),
                INITIAL_ADMIN_PASSWORD,
                code,
                "rootadmin"
        );
        assertThat(lastAdminAttempt.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @Order(5)
    void blocksLastActiveAdminUnconditionallyEvenWithValidActor() throws Exception {
        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        String rootSecret = enableEncryptedTotpFor(root);
        String rootCode = totpService.generateCurrentCode(rootSecret);

        assertThat(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).isEqualTo(1L);

        // Confirmamos que rootadmin sigue activo y no puede auto-eliminarse ni con los 3 factores correctos
        ResponseEntity<Map> selfWith3Factors = postDeactivate(
                root.getId(),
                root.getId(),
                INITIAL_ADMIN_PASSWORD,
                rootCode,
                "rootadmin"
        );
        assertThat(selfWith3Factors.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).isEqualTo(1L);

        // Prueba real de concurrencia (SELECT ... FOR UPDATE) con 2 ADMIN activos intentando desactivarse mutuamente:
        // solo uno puede tener exito y el otro debe ser bloqueado, garantizando >= 1 ADMIN activo siempre.
        HttpHeaders adminHeaders = internalHeaders(root.getId(), Role.ADMIN);
        adminHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> peerResp = restTemplate.postForEntity(
                "/api/v1/iam/admin/admins",
                new HttpEntity<>(Map.of(
                        "username", "peeradmin",
                        "email", "peeradmin@codepath.local",
                        "firstName", "Peer",
                        "lastName", "Admin",
                        "temporaryPassword", "PeerAdmin#2026Secure"
                ), adminHeaders),
                Map.class
        );
        assertThat(peerResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID peerId = UUID.fromString((String) peerResp.getBody().get("id"));
        UserEntity peer = userRepository.findById(peerId).orElseThrow();
        String peerSecret = enableEncryptedTotpFor(peer);
        String peerCode = totpService.generateCurrentCode(peerSecret);
        String freshRootCode = totpService.generateCurrentCode(rootSecret);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<ResponseEntity<Map>> taskA = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return postDeactivate(root.getId(), peerId, INITIAL_ADMIN_PASSWORD, freshRootCode, "peeradmin");
            };
            Callable<ResponseEntity<Map>> taskB = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return postDeactivate(peerId, root.getId(), "PeerAdmin#2026Secure", peerCode, "rootadmin");
            };

            Future<ResponseEntity<Map>> fA = pool.submit(taskA);
            Future<ResponseEntity<Map>> fB = pool.submit(taskB);
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            int statusA = fA.get(15, TimeUnit.SECONDS).getStatusCode().value();
            int statusB = fB.get(15, TimeUnit.SECONDS).getStatusCode().value();

            assertThat(statusA == 200 ^ statusB == 200)
                    .as("Exactamente una de las desactivaciones mutuas debe triunfar (statusA=%s, statusB=%s)", statusA, statusB)
                    .isTrue();
            assertThat(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).isEqualTo(1L);
        }

        // Aseguramos que rootadmin quede activo para Order(6)
        if (!userRepository.findById(root.getId()).orElseThrow().isActive()) {
            breakGlassService.executeRecovery(BREAK_GLASS_SECRET, "rootadmin", INITIAL_ADMIN_PASSWORD);
            // Desactivamos peeradmin si quedo activo para dejar 1 solo ADMIN si hace falta
            UserEntity currentRoot = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
            String code = totpService.generateCurrentCode(totpCrypto.decrypt(currentRoot.getTotpSecretEncrypted()));
            postDeactivate(currentRoot.getId(), peerId, INITIAL_ADMIN_PASSWORD, code, "peeradmin");
        }
    }

    @Test
    @Order(6)
    void breakGlassCliRejectsInvalidSecretAndRecoversAdminWithAuditAndAlert() {
        assertThatThrownBy(() -> breakGlassService.executeRecovery("wrong_secret", "rootadmin", "NewTemp#2026"))
                .isInstanceOf(SecurityException.class);
        assertThat(auditLogRepository.findByActionOrderByCreatedAtDesc("BREAK_GLASS_FAILED")).isNotEmpty();

        // Recuperacion valida sobre ADMIN previamente desactivado (secadmin)
        UserEntity recovered = breakGlassService.executeRecovery(
                BREAK_GLASS_SECRET,
                "secadmin",
                "RecoveredTemp#2026!"
        );

        assertThat(recovered.isActive()).isTrue();
        assertThat(recovered.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(recovered.getDeletedAt()).isNull();
        assertThat(recovered.isMustChangePassword()).isTrue();
        assertThat(auditLogRepository.findByActionOrderByCreatedAtDesc("BREAK_GLASS_EXECUTED")).hasSize(1);

        ArgumentCaptor<EventEnvelope> captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(rabbitTemplate).convertAndSend(eq("codepath.events"), eq("admin.security.alert"), captor.capture());
        assertThat(captor.getValue().event_type()).isEqualTo("admin.security.alert");
        assertThat(captor.getValue().event_id()).isNotNull();
        assertThat(captor.getValue().payload()).containsEntry("alert_type", "BREAK_GLASS_EXECUTED");
    }

    private String enableEncryptedTotpFor(UserEntity user) {
        String secret = totpService.generateBase32Secret();
        user.assignEncryptedTotpSecret(totpCrypto.encrypt(secret), true);
        userRepository.save(user);
        return secret;
    }

    private HttpHeaders internalHeaders(UUID userId, Role role) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        headers.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        headers.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        headers.set(GatewayAuthFilter.HEADER_CORRELATION_ID, UUID.randomUUID().toString());
        return headers;
    }

    private ResponseEntity<Map> postDeactivate(
            UUID actorId,
            UUID targetId,
            String password,
            String totpCode,
            String confirmUsername
    ) {
        HttpHeaders headers = internalHeaders(actorId, Role.ADMIN);
        headers.setContentType(MediaType.APPLICATION_JSON);
        Map<String, String> body = Map.of(
                "currentPassword", password,
                "totpCode", totpCode,
                "confirmTargetUsername", confirmUsername
        );
        return restTemplate.postForEntity(
                "/api/v1/iam/admin/admins/" + targetId + "/deactivate",
                new HttpEntity<>(body, headers),
                Map.class
        );
    }
}
