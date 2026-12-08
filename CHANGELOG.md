# Changelog

Todos los cambios notables de **CodePath** se documentan en este archivo siguiendo [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y Versionado Semántico (`SemVer`).

## [0.1.0-F0] - 2026-12-08

### Añadido

- **Documentación y gobernanza (`Doc-0`)**: `AGENTS.md`, `docs/readme.md`, `docs/plan.md`, `docs/design.md`, `.gitignore` y skills modulares en `.agent/skills/*`.
- **Infraestructura Docker base (`F0.1`)**: `infra/docker-compose.yml` con PostgreSQL 16 (`pgvector`, 6 BDs aisladas vía `infra/postgres/init-databases.sh`), MongoDB 7 (`ai_transcripts`, `engagement_chat` vía `infra/mongo/init-mongo.js`), Redis 7, RabbitMQ 3.13 (`codepath.events` + DLQ), Mailpit y Judge0 CE `1.13.1` bajo perfil opcional `sandbox`; `.env.example`, `.gitattributes` (LF para `*.sh`) e `infra/scripts/verify-infra.ps1`.
- **API Gateway (`F0.2`)**: `/gateway` (Java 21, Spring Boot 3.4.3, Spring Cloud Gateway 2024.0.0) con validación JWT RS256 local (`infra/scripts/gen-dev-keys.ps1` + `DevJwtTool.java`, preparado para JWKS de `ms-iam-config` en F1.2), rate limit con Redis, CORS, `AntiSpoofingHeadersFilter`, `InternalHeadersGatewayFilter`, propagación reactiva de `X-Correlation-Id` (Micrometer Context Propagation) y logs JSON.
- **Contratos y ADRs (`F0.3`)**: especificaciones OpenAPI 3.1 en `docs/contracts/openapi/` (`gateway`, `iam-config`, `academic`, `gamification`, `ai`, `engagement`), AsyncAPI 2.6.0 en `docs/contracts/asyncapi/platform-events.yaml`, reglas Spectral (`.spectral.yaml`) y decisiones `ADR-001`..`ADR-003`.
- **Frontend Shell (`F0.4`)**: SPA Angular 19 en `/frontend` (Node `22.23.5` LTS) con Tailwind CSS 3.4 y tokens `docs/design.md`, `lucide-angular`, `@ngx-translate` (`es.json`), `ViewportService`, `desktopOnlyGuard` (`< 1024px`), `DesktopOnlyBannerComponent`, `correlationIdInterceptor`, `AppShellComponent` y vistas base `/dashboard` y `/workspace`.
- **Walking Skeleton E2E (`F0.5`)**: proxy Angular `frontend/proxy.conf.json` (`angular.json`) y script `infra/scripts/smoke-f0.ps1` verificando `Frontend (:4200) → Gateway (:8080) → /actuator/health` (Redis `UP`), `401`/`200` en `/api/v1/gateway/ping-auth` y propagación de `X-Correlation-Id` en headers HTTP y logs JSON.
