package com.codepath.gateway;

import com.codepath.gateway.config.JwtDecoderConfig;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.test.StepVerifier;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JwtDecoderJwksIntegrationTest {

    @Test
    void decodesRs256JwtAgainstJwksEndpoint() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();

        RSAKey rsaJwk = new RSAKey.Builder((RSAPublicKey) kp.getPublic())
                .keyID("codepath-rsa-1")
                .algorithm(JWSAlgorithm.RS256)
                .build();
        String jwksJson = new JWKSet(rsaJwk.toPublicJWK()).toString();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/iam/.well-known/jwks.json", exchange -> {
            byte[] bytes = jwksJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();

        try {
            String jwksUri = "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1/iam/.well-known/jwks.json";
            ReactiveJwtDecoder decoder = new JwtDecoderConfig().reactiveJwtDecoder(jwksUri, "");

            Instant now = Instant.now();
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .subject("11111111-1111-1111-1111-111111111111")
                    .issuer("codepath-iam")
                    .claim("role", "ALUMNO")
                    .claim("email", "alu@codepath.edu.ar")
                    .claim("legajo", "12345")
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(now.plusSeconds(300)))
                    .build();
            SignedJWT signed = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("codepath-rsa-1").build(),
                    claims
            );
            signed.sign(new RSASSASigner((RSAPrivateKey) kp.getPrivate()));

            StepVerifier.create(decoder.decode(signed.serialize()))
                    .assertNext((Jwt decoded) -> {
                        assertEquals("11111111-1111-1111-1111-111111111111", decoded.getSubject());
                        assertEquals("ALUMNO", decoded.getClaimAsString("role"));
                        assertEquals("alu@codepath.edu.ar", decoded.getClaimAsString("email"));
                        assertEquals("12345", decoded.getClaimAsString("legajo"));
                    })
                    .verifyComplete();
        } finally {
            server.stop(0);
        }
    }
}
