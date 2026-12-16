package com.codepath.gateway.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

/**
 * Token de autenticacion efimero resuelto desde un ticket SSE de un solo uso en Redis (F4.3).
 */
public class SseTicketAuthenticationToken extends AbstractAuthenticationToken {

    private final String userId;
    private final String role;
    private final String email;
    private final String legajo;

    public SseTicketAuthenticationToken(String userId, String role, String email, String legajo) {
        super(role != null && !role.isBlank()
                ? List.of(new SimpleGrantedAuthority("ROLE_" + role))
                : List.of());
        this.userId = userId;
        this.role = role;
        this.email = email;
        this.legajo = legajo;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public Object getPrincipal() {
        return userId;
    }

    @Override
    public String getName() {
        return userId;
    }

    public String getUserId() {
        return userId;
    }

    public String getRole() {
        return role;
    }

    public String getEmail() {
        return email;
    }

    public String getLegajo() {
        return legajo;
    }
}
