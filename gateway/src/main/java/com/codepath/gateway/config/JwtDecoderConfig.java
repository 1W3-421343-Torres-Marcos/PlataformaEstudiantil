package com.codepath.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Configura validación JWT RS256:
 * - F0: clave pública RSA local de prueba.
 * - F1.2+: endpoint JWKS de ms-iam-config sin cambiar filtros ni reglas de seguridad.
 */
@Configuration
public class JwtDecoderConfig {

    @Bean
    @ConditionalOnMissingBean(ReactiveJwtDecoder.class)
    public ReactiveJwtDecoder reactiveJwtDecoder(
            @Value("${app.security.jwks-uri:}") String jwksUri,
            @Value("${app.security.local-public-key-path:}") String localPublicKeyPath) {
        if (StringUtils.hasText(jwksUri)) {
            return NimbusReactiveJwtDecoder.withJwkSetUri(jwksUri.trim()).build();
        }
        if (StringUtils.hasText(localPublicKeyPath)) {
            RSAPublicKey publicKey = loadRsaPublicKey(Path.of(localPublicKeyPath.trim()));
            return NimbusReactiveJwtDecoder.withPublicKey(publicKey).build();
        }
        throw new IllegalStateException(
                "Debe configurarse app.security.jwks-uri o app.security.local-public-key-path para validar JWT RS256.");
    }

    private RSAPublicKey loadRsaPublicKey(Path pemPath) {
        try {
            String pem = Files.readString(pemPath, StandardCharsets.UTF_8)
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s", "");
            byte[] decoded = Base64.getDecoder().decode(pem);
            X509EncodedKeySpec keySpec = new X509EncodedKeySpec(decoded);
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(keySpec);
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo cargar la clave pública RSA local desde " + pemPath, ex);
        }
    }
}
