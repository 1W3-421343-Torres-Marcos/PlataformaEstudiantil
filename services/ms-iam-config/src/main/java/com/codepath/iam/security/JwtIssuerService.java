package com.codepath.iam.security;

import com.codepath.iam.domain.model.UserEntity;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

/**
 * Emite JWT RS256 y expone JWKSet publico cargando un par RSA persistente desde archivo/entorno.
 */
@Service
public class JwtIssuerService {

    private final RSAPrivateKey privateKey;
    private final RSAKey publicJwk;
    private final JWKSet jwkSet;
    private final String issuer;
    private final String keyId;
    private final long expirationSeconds;
    private final Clock clock;

    public JwtIssuerService(
            @Value("${app.security.jwt-private-key-path:}") String privateKeyPath,
            @Value("${app.security.jwt-public-key-path:}") String publicKeyPath,
            @Value("${app.security.jwt-issuer:codepath-iam}") String issuer,
            @Value("${app.security.jwt-key-id:codepath-rsa-1}") String keyId,
            @Value("${app.security.jwt-expiration-seconds:3600}") long expirationSeconds,
            Clock clock
    ) {
        if (!StringUtils.hasText(privateKeyPath) || !StringUtils.hasText(publicKeyPath)) {
            throw new IllegalStateException(
                    "Debe configurarse IAM_JWT_PRIVATE_KEY_PATH e IAM_JWT_PUBLIC_KEY_PATH (par RSA persistente).");
        }
        this.privateKey = loadPrivateKey(Path.of(privateKeyPath.trim()));
        RSAPublicKey publicKey = loadPublicKey(Path.of(publicKeyPath.trim()));
        this.issuer = issuer;
        this.keyId = keyId;
        this.expirationSeconds = expirationSeconds;
        this.clock = clock;
        this.publicJwk = new RSAKey.Builder(publicKey)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .keyID(keyId)
                .build();
        this.jwkSet = new JWKSet(this.publicJwk.toPublicJWK());
    }

    public IssuedToken issueAccessToken(UserEntity user) {
        Instant now = clock.instant();
        Instant expiresAt = now.plusSeconds(expirationSeconds);

        JWTClaimsSet.Builder claimsBuilder = new JWTClaimsSet.Builder()
                .jwtID(UUID.randomUUID().toString())
                .issuer(issuer)
                .subject(user.getId().toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(expiresAt))
                .claim("role", user.getRole().name())
                .claim("username", user.getUsername())
                .claim("email", user.getEmail());

        if (StringUtils.hasText(user.getLegajo())) {
            claimsBuilder.claim("legajo", user.getLegajo());
        }

        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .keyID(keyId)
                .build();

        SignedJWT signedJwt = new SignedJWT(header, claimsBuilder.build());
        try {
            signedJwt.sign(new RSASSASigner(privateKey));
        } catch (JOSEException ex) {
            throw new IllegalStateException("Error firmando JWT RS256", ex);
        }
        return new IssuedToken(signedJwt.serialize(), expirationSeconds, expiresAt);
    }

    public Map<String, Object> getPublicJwks() {
        return jwkSet.toJSONObject();
    }

    private RSAPrivateKey loadPrivateKey(Path pemPath) {
        try {
            String pem = Files.readString(pemPath, StandardCharsets.UTF_8)
                    .replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replaceAll("\\s", "");
            byte[] der = Base64.getDecoder().decode(pem);
            return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo cargar clave privada RSA persistente desde " + pemPath, ex);
        }
    }

    private RSAPublicKey loadPublicKey(Path pemPath) {
        try {
            String pem = Files.readString(pemPath, StandardCharsets.UTF_8)
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s", "");
            byte[] der = Base64.getDecoder().decode(pem);
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo cargar clave publica RSA persistente desde " + pemPath, ex);
        }
    }

    public record IssuedToken(String accessToken, long expiresInSeconds, Instant expiresAt) {
    }
}
