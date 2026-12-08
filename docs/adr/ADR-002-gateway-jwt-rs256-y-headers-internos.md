# ADR-002: API Gateway de Borde con JWT RS256, Anti-Spoofing y Context Propagation

- **Estado**: Aceptado
- **Fecha**: 2026-12-08
- **Trazabilidad**: `RF-NFR-02`, `RF-NFR-04`

## Contexto

La arquitectura expone 5 microservicios heterogéneos (4 en Java 21/Spring Boot y 1 en Python/FastAPI) más SSE y WebSockets hacia una SPA Angular. Se requiere validar autenticación, aplicar rate-limiting y propagar trazabilidad en un único punto de entrada sin acoplar el arranque de F0 a la implementación completa de `ms-iam-config` (F1.2).

## Decisión

1. Centralizar el borde HTTP/SSE/WS en `/gateway` (Spring Cloud Gateway sobre WebFlux/Netty) validando JWT `RS256`:
   - **En F0**: `JwtDecoderConfig` valida contra clave pública RSA local de prueba generada por `/infra/scripts/gen-dev-keys.ps1` (en `infra/data/dev-keys/`, ignorado por `.gitignore`).
   - **Desde F1.2**: al configurar `JWKS_URI`, conmuta sin cambios de código ni filtros hacia `NimbusReactiveJwtDecoder.withJwkSetUri(...)` consumiendo el JWKS de `ms-iam-config`.
2. Sanitizar en `AntiSpoofingHeadersFilter` cualquier header `X-User-Id`, `X-User-Role` o `X-Gateway-Secret` entrante del cliente, e inyectar valores verificados solo downstream en `InternalHeadersGatewayFilter`.
3. Propagar `X-Correlation-Id` entre hilos Netty/Reactor mediante `io.micrometer:context-propagation`, `spring.reactor.context-propagation=auto` y `ThreadLocalAccessor` enlazado a `MDC`, emitiendo logs JSON estructurados.
4. Ocultar detalles de Actuator por defecto (`management.endpoint.health.show-details=never`) y habilitar `always` únicamente en perfil `dev`.

## Consecuencias

- **Positivas**: los microservicios internos confían en `X-User-Id`/`X-User-Role` + `X-Gateway-Secret` sin replicar lógica JWT/CORS; la trazabilidad no se pierde ni se cruza en Netty; F0 avanza sin bloqueo por F1.2.
- **Negativas / Costos**: en red Docker privada debe garantizarse que solo el Gateway sea alcanzable desde el exterior y mantener sincronizada la rotación del `GATEWAY_INTERNAL_SECRET`.
