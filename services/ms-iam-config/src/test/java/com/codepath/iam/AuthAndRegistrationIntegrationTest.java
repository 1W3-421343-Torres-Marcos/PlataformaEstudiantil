package com.codepath.iam;

import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.model.UserEntity;
import com.codepath.iam.domain.model.UserStatus;
import com.codepath.iam.domain.repository.TermsAcceptanceRepository;
import com.codepath.iam.domain.repository.UserRepository;
import com.codepath.iam.domain.service.TotpService;
import com.codepath.iam.messaging.EventEnvelope;
import com.codepath.iam.messaging.IamEventPublisher;
import com.codepath.iam.security.GatewayAuthFilter;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.SimpleMailMessage;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

class AuthAndRegistrationIntegrationTest extends AbstractIamIntegrationTest {

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    UserRepository userRepository;

    @Autowired
    TermsAcceptanceRepository termsAcceptanceRepository;

    @Autowired
    TotpService totpService;

    @Test
    void jwksEndpointExposesPersistentRsaPublicKey() throws Exception {
        ResponseEntity<String> response = restTemplate.getForEntity("/api/v1/iam/.well-known/jwks.json", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

        JWKSet jwkSet = JWKSet.parse(response.getBody());
        assertThat(jwkSet.getKeys()).hasSize(1);
        RSAKey key = jwkSet.getKeys().getFirst().toRSAKey();
        assertThat(key.getKeyID()).isEqualTo("codepath-rsa-1");
        assertThat(key.isPrivate()).isFalse();
    }

    @Test
    void enforcesTwoStepEligibilityAndSingleUseActivationViaMailpitAndRabbitMq() {
        // 1. Auto-registro ADMIN rechazado (403)
        ResponseEntity<Map> adminSelfReg = postJson("/api/v1/iam/register", Map.of(
                "firstName", "Bad",
                "lastName", "Admin",
                "legajo", "ADM-999",
                "email", "badadmin@codepath.edu.ar",
                "username", "badadmin_reg",
                "password", "StrongPass#2026",
                "role", "ADMIN"
        ));
        assertThat(adminSelfReg.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(adminSelfReg.getBody()).containsEntry("error", "ADMIN_SELF_REGISTRATION_FORBIDDEN");

        // 2. ALUMNO fuera de dominio universitario rechazado (403)
        ResponseEntity<Map> wrongDomain = postJson("/api/v1/iam/register", Map.of(
                "firstName", "Ana",
                "lastName", "Perez",
                "legajo", "ALU-901",
                "email", "ana@gmail.com",
                "username", "anaperez901",
                "password", "StrongPass#2026",
                "role", "ALUMNO"
        ));
        assertThat(wrongDomain.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(wrongDomain.getBody()).containsEntry("error", "STUDENT_DOMAIN_NOT_ALLOWED");

        // 3. PROFESOR fuera de lista blanca rechazado (403)
        ResponseEntity<Map> notWhitelisted = postJson("/api/v1/iam/register", Map.of(
                "firstName", "Carlos",
                "lastName", "Docente",
                "legajo", "PROF-501",
                "email", "prof.f12@codepath.edu.ar",
                "username", "prof_f12",
                "password", "StrongPass#2026",
                "role", "PROFESOR"
        ));
        assertThat(notWhitelisted.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(notWhitelisted.getBody()).containsEntry("error", "PROFESSOR_NOT_WHITELISTED");

        // 4. ADMIN agrega profesor a whitelist
        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        HttpHeaders adminHeaders = internalHeaders(root.getId(), Role.ADMIN);
        adminHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> wlResp = restTemplate.postForEntity(
                "/api/v1/iam/admin/whitelist/professors",
                new HttpEntity<>(Map.of("email", "prof.f12@codepath.edu.ar"), adminHeaders),
                Map.class
        );
        assertThat(wlResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // 5. PROFESOR se registra y queda PENDING_ACTIVATION
        ResponseEntity<Map> profReg = postJson("/api/v1/iam/register", Map.of(
                "firstName", "Carlos",
                "lastName", "Docente",
                "legajo", "PROF-501",
                "email", "prof.f12@codepath.edu.ar",
                "username", "prof_f12",
                "password", "StrongPass#2026",
                "role", "PROFESOR"
        ));
        assertThat(profReg.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(profReg.getBody()).containsEntry("status", "PENDING_ACTIVATION");

        ArgumentCaptor<SimpleMailMessage> mailCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender, atLeastOnce()).send(mailCaptor.capture());
        String mailText = mailCaptor.getValue().getText();
        String token = extractActivationToken(mailText);

        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(IamEventPublisher.ROUTING_USER_ACTIVATION_REQUESTED),
                any(EventEnvelope.class)
        );

        // 6. Activacion single-use exitosa + eventos user.activated / user.registered
        ResponseEntity<Map> activated = postJson("/api/v1/iam/register/activate", Map.of("token", token));
        assertThat(activated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(activated.getBody()).containsEntry("status", "ACTIVE");

        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(IamEventPublisher.ROUTING_USER_ACTIVATED),
                any(EventEnvelope.class)
        );
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("codepath.events"),
                eq(IamEventPublisher.ROUTING_USER_REGISTERED),
                any(EventEnvelope.class)
        );

        // Reuso del token rechazado (single-use)
        ResponseEntity<Map> replayActivate = postJson("/api/v1/iam/register/activate", Map.of("token", token));
        assertThat(replayActivate.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(replayActivate.getBody()).containsEntry("error", "INVALID_OR_EXPIRED_ACTIVATION_TOKEN");
    }

    @Test
    void fullStudentAuthTotpAntiReplayTerms4PointsJwtRs256AndVisibility() throws Exception {
        // Registro y activacion ALUMNO con dominio permitido
        ResponseEntity<Map> reg = postJson("/api/v1/iam/register", Map.of(
                "firstName", "Lucia",
                "lastName", "Gomez",
                "legajo", "ALU-1042",
                "email", "lucia.gomez@codepath.edu.ar",
                "username", "luciagomez",
                "password", "StudentPass#2026",
                "role", "ALUMNO"
        ));
        assertThat(reg.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID studentId = UUID.fromString((String) reg.getBody().get("userId"));

        ArgumentCaptor<SimpleMailMessage> mailCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender, atLeastOnce()).send(mailCaptor.capture());
        String activationToken = extractActivationToken(mailCaptor.getValue().getText());

        ResponseEntity<Map> actResp = postJson("/api/v1/iam/register/activate", Map.of("token", activationToken));
        assertThat(actResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Paso 1 Login: devuelve TOTP_SETUP_REQUIRED con secreto y otpauthUri
        ResponseEntity<Map> loginResp = postJson("/api/v1/iam/auth/login", Map.of(
                "identifier", "luciagomez",
                "password", "StudentPass#2026"
        ));
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(loginResp.getBody()).containsEntry("nextStep", "TOTP_SETUP_REQUIRED");
        String challengeToken = (String) loginResp.getBody().get("challengeToken");
        String manualSecret = (String) loginResp.getBody().get("manualSecret");
        assertThat((String) loginResp.getBody().get("otpauthUri")).startsWith("otpauth://totp/");

        // Secreto almacenado cifrado con AES-256-GCM en db_iam
        UserEntity storedStudent = userRepository.findById(studentId).orElseThrow();
        assertThat(storedStudent.getTotpSecretEncrypted()).startsWith("v1:");
        assertThat(storedStudent.getTotpSecretEncrypted()).doesNotContain(manualSecret);

        // Paso 2 Verificar TOTP -> pide T&C 4 puntos
        String totpCode = totpService.generateCurrentCode(manualSecret);
        ResponseEntity<Map> totpResp = postJson("/api/v1/iam/auth/totp/verify", Map.of(
                "challengeToken", challengeToken,
                "code", totpCode
        ));
        assertThat(totpResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(totpResp.getBody()).containsEntry("status", "TERMS_ACCEPTANCE_REQUIRED");
        String onboardingToken = (String) totpResp.getBody().get("onboardingToken");

        // Anti-replay TOTP en Redis: nuevo login con mismo codigo en la misma ventana debe rechazarse
        ResponseEntity<Map> secondLogin = postJson("/api/v1/iam/auth/login", Map.of(
                "identifier", "luciagomez",
                "password", "StudentPass#2026"
        ));
        assertThat(secondLogin.getBody()).containsEntry("nextStep", "TOTP_REQUIRED");
        ResponseEntity<Map> replayTotp = postJson("/api/v1/iam/auth/totp/verify", Map.of(
                "challengeToken", secondLogin.getBody().get("challengeToken"),
                "code", totpCode
        ));
        assertThat(replayTotp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(replayTotp.getBody()).containsEntry("error", "TOTP_CODE_ALREADY_USED");

        // Paso 3 T&C: rechaza si falta uno de los 4 puntos
        ResponseEntity<Map> partialTerms = postJson("/api/v1/iam/auth/terms/accept", Map.of(
                "onboardingToken", onboardingToken,
                "acceptAcademicRetention", true,
                "acceptSocialChatPurge", true,
                "acceptAnonymousSurveys", false,
                "acceptLlmProviders", true
        ));
        assertThat(partialTerms.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(partialTerms.getBody()).containsEntry("error", "TERMS_ALL_FOUR_POINTS_REQUIRED");

        // Aceptacion completa de 4 puntos emite JWT RS256 verificable contra JWKS
        ResponseEntity<Map> fullTerms = postJson("/api/v1/iam/auth/terms/accept", Map.of(
                "onboardingToken", onboardingToken,
                "acceptAcademicRetention", true,
                "acceptSocialChatPurge", true,
                "acceptAnonymousSurveys", true,
                "acceptLlmProviders", true
        ));
        assertThat(fullTerms.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fullTerms.getBody()).containsEntry("status", "AUTHENTICATED");
        assertThat(fullTerms.getBody()).containsEntry("role", "ALUMNO");
        assertThat(termsAcceptanceRepository.findByUserIdOrderByAcceptedAtDesc(studentId)).hasSize(1);

        String jwtString = (String) fullTerms.getBody().get("accessToken");
        String jwksJson = restTemplate.getForObject("/api/v1/iam/.well-known/jwks.json", String.class);
        JWKSet jwkSet = JWKSet.parse(jwksJson);
        SignedJWT parsedJwt = SignedJWT.parse(jwtString);
        JWSVerifier verifier = new RSASSAVerifier(jwkSet.getKeyByKeyId("codepath-rsa-1").toRSAKey());
        assertThat(parsedJwt.verify(verifier)).isTrue();
        assertThat(parsedJwt.getJWTClaimsSet().getSubject()).isEqualTo(studentId.toString());
        assertThat(parsedJwt.getJWTClaimsSet().getStringClaim("role")).isEqualTo("ALUMNO");
        assertThat(parsedJwt.getJWTClaimsSet().getStringClaim("email")).isEqualTo("lucia.gomez@codepath.edu.ar");
        assertThat(parsedJwt.getJWTClaimsSet().getStringClaim("legajo")).isEqualTo("ALU-1042");

        // Onboarding primer login: vinculacion GitHub + avatar
        HttpHeaders studentHeaders = internalHeaders(studentId, Role.ALUMNO);
        studentHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> onboardingResp = restTemplate.exchange(
                "/api/v1/iam/me/onboarding",
                HttpMethod.PATCH,
                new HttpEntity<>(Map.of("githubUsername", "lucia-dev", "avatarId", "avatar-owl-01"), studentHeaders),
                Map.class
        );
        assertThat(onboardingResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(onboardingResp.getBody()).containsEntry("githubUsername", "lucia-dev");
        assertThat(onboardingResp.getBody()).containsEntry("firstLoginCompleted", true);

        // Visibilidad estricta: ALUMNO no puede consultar otro usuario (403); ADMIN si puede (200)
        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        ResponseEntity<Map> crossProfile = restTemplate.exchange(
                "/api/v1/iam/users/" + root.getId(),
                HttpMethod.GET,
                new HttpEntity<>(studentHeaders),
                Map.class
        );
        assertThat(crossProfile.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(crossProfile.getBody()).containsEntry("error", "USER_VISIBILITY_FORBIDDEN");

        HttpHeaders adminHeaders = internalHeaders(root.getId(), Role.ADMIN);
        ResponseEntity<Map> adminView = restTemplate.exchange(
                "/api/v1/iam/users/" + studentId,
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders),
                Map.class
        );
        assertThat(adminView.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminView.getBody()).containsEntry("username", "luciagomez");
    }

    @Test
    void enforcesForcedInitialPasswordChangeBeforeIssuingJwtForNewAdmin() {
        UserEntity root = userRepository.findByUsernameIgnoreCase("rootadmin").orElseThrow();
        HttpHeaders adminHeaders = internalHeaders(root.getId(), Role.ADMIN);
        adminHeaders.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<Map> created = restTemplate.postForEntity(
                "/api/v1/iam/admin/admins",
                new HttpEntity<>(Map.of(
                        "username", "forcedadmin",
                        "email", "forcedadmin@codepath.local",
                        "firstName", "Forced",
                        "lastName", "Admin",
                        "temporaryPassword", "TempAdmin#2026"
                ), adminHeaders),
                Map.class
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<Map> login = postJson("/api/v1/iam/auth/login", Map.of(
                "identifier", "forcedadmin",
                "password", "TempAdmin#2026"
        ));
        String challengeToken = (String) login.getBody().get("challengeToken");
        String secret = (String) login.getBody().get("manualSecret");

        ResponseEntity<Map> verifyResp = postJson("/api/v1/iam/auth/totp/verify", Map.of(
                "challengeToken", challengeToken,
                "code", totpService.generateCurrentCode(secret)
        ));
        assertThat(verifyResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(verifyResp.getBody()).containsEntry("status", "PASSWORD_CHANGE_REQUIRED");
        String onboardingToken = (String) verifyResp.getBody().get("onboardingToken");

        ResponseEntity<Map> changeResp = postJson("/api/v1/iam/auth/password/change-required", Map.of(
                "onboardingToken", onboardingToken,
                "newPassword", "FinalAdmin#2026Secure"
        ));
        assertThat(changeResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(changeResp.getBody()).containsEntry("status", "TERMS_ACCEPTANCE_REQUIRED");
        String nextToken = (String) changeResp.getBody().get("onboardingToken");

        ResponseEntity<Map> termsResp = postJson("/api/v1/iam/auth/terms/accept", Map.of(
                "onboardingToken", nextToken,
                "acceptAcademicRetention", true,
                "acceptSocialChatPurge", true,
                "acceptAnonymousSurveys", true,
                "acceptLlmProviders", true
        ));
        assertThat(termsResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(termsResp.getBody()).containsEntry("status", "AUTHENTICATED");
        assertThat(termsResp.getBody().get("accessToken")).isNotNull();

        UserEntity updated = userRepository.findByUsernameIgnoreCase("forcedadmin").orElseThrow();
        assertThat(updated.isMustChangePassword()).isFalse();
        assertThat(updated.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    private ResponseEntity<Map> postJson(String path, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.postForEntity(path, new HttpEntity<>(body, headers), Map.class);
    }

    private HttpHeaders internalHeaders(UUID userId, Role role) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(GatewayAuthFilter.HEADER_GATEWAY_SECRET, GATEWAY_SECRET);
        headers.set(GatewayAuthFilter.HEADER_USER_ID, userId.toString());
        headers.set(GatewayAuthFilter.HEADER_USER_ROLE, role.name());
        headers.set(GatewayAuthFilter.HEADER_CORRELATION_ID, UUID.randomUUID().toString());
        return headers;
    }

    private String extractActivationToken(String mailBody) {
        int idx = mailBody.indexOf("token=");
        assertThat(idx).isGreaterThanOrEqualTo(0);
        String tail = mailBody.substring(idx + "token=".length());
        int end = tail.indexOf('\n');
        return (end > 0 ? tail.substring(0, end) : tail).trim();
    }
}
