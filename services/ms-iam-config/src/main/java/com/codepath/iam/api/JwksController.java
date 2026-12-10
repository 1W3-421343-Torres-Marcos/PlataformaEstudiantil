package com.codepath.iam.api;

import com.codepath.iam.security.JwtIssuerService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Expone la clave publica RS256 en formato JWKS para validacion en API Gateway (RF-NFR-02).
 */
@RestController
public class JwksController {

    private final JwtIssuerService jwtIssuerService;

    public JwksController(JwtIssuerService jwtIssuerService) {
        this.jwtIssuerService = jwtIssuerService;
    }

    @GetMapping({"/api/v1/iam/.well-known/jwks.json", "/.well-known/jwks.json"})
    public Map<String, Object> jwks() {
        return jwtIssuerService.getPublicJwks();
    }
}
