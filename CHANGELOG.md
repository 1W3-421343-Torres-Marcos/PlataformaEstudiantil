# Changelog

Todos los cambios notables de **CodePath** se documentan en este archivo siguiendo [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y Versionado Semántico (`SemVer`).

## [0.2.0-F1] - 2026-12-09

### Añadido

- **Roles y Gobierno `ms-iam-config` (`F1.1`)**: microservicio Java 21 / Spring Boot 3.4 (`/services/ms-iam-config`), Flyway `V1` (`db_iam`), seeder `ADMIN` inicial desde `.env`, cifrado AES-256-GCM de secretos TOTP, bloqueo `FOR UPDATE` del último `ADMIN`, baja lógica con triple confirmación (password + TOTP + username), CLI `break-glass` auditado y evento `admin.security.alert` (`RF-ROL-01..06`).
- **Auth 2FA, Alta en 2 Pasos, T&C y JWKS (`F1.2`)**: registro con whitelist/dominios y activación single-use Redis + Mailpit, TOTP RFC 6238 con anti-replay Redis, cambio forzado de contraseña inicial, T&C de 4 puntos (`RF-NFR-09`), emisión JWT RS256 con par RSA persistente y `/.well-known/jwks.json`, onboarding GitHub/avatar y switch JWKS en `/gateway` con propagación `X-User-Email`/`X-User-Legajo` (`RF-USR-01..08`, `RF-NFR-02`).
- **Parámetros `PAR-01..18` y Auditoría (`F1.3`)**: Flyway `V3` (`global_parameters`, `global_parameter_history` forward-only, `user_preferences`), caché Redis con invalidación y evento `config.parameter.updated`, preferencias de idioma y consulta paginada `audit_logs` (`RF-CFG-01..06`, `RF-NFR-10`).
- **Padrón y Admisión `ms-academic` (`F1.4`)**: microservicio `/services/ms-academic` (`db_academic`), padrón por curso con CRUD lógico y carga CSV acumulativa parcial, código de invitación regenerable, bloqueo `PENDING_ROSTER` y excepciones auditadas con motivo visible a `ADMIN` (`RF-USR-05b..05i`).
- **Cursos, Ciclo de Vida y Roadmaps Lineales (`F1.5`)**: Flyway `V2`, templates de curso, transiciones `DRAFT → ACTIVE → ARCHIVED` con hooks HTTP fail-closed (`RestAiCalibrationGateway`, `RestGamificationClosureGateway`, sin override `ADMIN`), perfil aislado `dev-f1-stub`, roadmaps por umbral XP (`PAR-08`) y modo solo lectura estricto en `ARCHIVED` (`RF-CUR-01..09`).
- **Desafíos y Sandbox Judge0 (`F1.6`)**: resolución WSL2 cgroup v2 en Judge0 `1.13.1` (`judge0.conf` + `ADR-004`), Flyway `V3` (`challenges`, `challenge_submissions`), ejecución 3 fases fuera de `@Transactional` sin retener HikariCP, proyección XP temporal aislada bajo `@Profile("dev-f1-stub")`, eventos `challenge.submitted/completed/failed` y contratos OpenAPI/AsyncAPI validados (`RF-DES-01..08`, `PAR-13`).
- **Vistas Angular F1 (`F1.7`)**: SPA Angular 19 en `/frontend` con `AuthService`, `authInterceptor`, `authGuard`, `roleGuard`, flujo Login/2FA/Password/T&C y Registro/Activación, panel `ADMIN` `PAR-01..18`, gestión de cursos y ciclo de vida, padrón CSV + excepciones, roadmap lineal + creación de desafíos, `MonacoEditorComponent` conectado a Judge0 y `100%` strings i18n en `es.json` (`15/15` tests en verde).

### Corregido

- **Panel `PAR-*` (`F1.7`)**: soporte de parseo para `JSON_OBJECT`, `JSON_ARRAY` y `PERCENT` en `ParametersAdminComponent` (`de3226c`), y renderizado del historial de vigencia en modal centrado con indicador de carga (`bf3c37d`).
- **Cursos propios del alumno (`F1.7`, `RF-USR-05h`)**: nuevo endpoint `GET /api/v1/academic/enrollments/mine` en `ms-academic` (sincronizado en `academic.yaml`) y sección **Mis cursos e inscripciones** en `/courses` para ver cursos validados sin reingresar el código (`26090fc`).
- **Alineación contrato desafíos/entregas (`F1.7`, `RF-DES-01..08`)**: alineación en frontend de `ChallengeDifficulty` (`BASICO`/`MEDIO`/`AVANZADO`), `subtype` (`ALGORITHMS`), `testCases[].expectedOutput`, `TheoreticalConfig.correctIndex`/`selectedIndex`, `ERROR_SANDBOX`, handler `400 INVALID_REQUEST_PAYLOAD` en `ms-academic` y envío de `Content-Length` explícito en `Judge0Client` para evitar `422` en Puma/Rails.

## [0.1.0-F0] - 2026-12-08

### Añadido

- **Documentación y gobernanza (`Doc-0`)**: `AGENTS.md`, `docs/readme.md`, `docs/plan.md`, `docs/design.md`, `.gitignore` y skills modulares en `.agent/skills/*`.
- **Infraestructura Docker base (`F0.1`)**: `infra/docker-compose.yml` con PostgreSQL 16 (`pgvector`, 6 BDs aisladas vía `infra/postgres/init-databases.sh`), MongoDB 7 (`ai_transcripts`, `engagement_chat` vía `infra/mongo/init-mongo.js`), Redis 7, RabbitMQ 3.13 (`codepath.events` + DLQ), Mailpit y Judge0 CE `1.13.1` bajo perfil opcional `sandbox`; `.env.example`, `.gitattributes` (LF para `*.sh`) e `infra/scripts/verify-infra.ps1`.
- **API Gateway (`F0.2`)**: `/gateway` (Java 21, Spring Boot 3.4.3, Spring Cloud Gateway 2024.0.0) con validación JWT RS256 local (`infra/scripts/gen-dev-keys.ps1` + `DevJwtTool.java`, preparado para JWKS de `ms-iam-config` en F1.2), rate limit con Redis, CORS, `AntiSpoofingHeadersFilter`, `InternalHeadersGatewayFilter`, propagación reactiva de `X-Correlation-Id` (Micrometer Context Propagation) y logs JSON.
- **Contratos y ADRs (`F0.3`)**: especificaciones OpenAPI 3.1 en `docs/contracts/openapi/` (`gateway`, `iam-config`, `academic`, `gamification`, `ai`, `engagement`), AsyncAPI 2.6.0 en `docs/contracts/asyncapi/platform-events.yaml`, reglas Spectral (`.spectral.yaml`) y decisiones `ADR-001`..`ADR-003`.
- **Frontend Shell (`F0.4`)**: SPA Angular 19 en `/frontend` (Node `22.23.5` LTS) con Tailwind CSS 3.4 y tokens `docs/design.md`, `lucide-angular`, `@ngx-translate` (`es.json`), `ViewportService`, `desktopOnlyGuard` (`< 1024px`), `DesktopOnlyBannerComponent`, `correlationIdInterceptor`, `AppShellComponent` y vistas base `/dashboard` y `/workspace`.
- **Walking Skeleton E2E (`F0.5`)**: proxy Angular `frontend/proxy.conf.json` (`angular.json`) y script `infra/scripts/smoke-f0.ps1` verificando `Frontend (:4200) → Gateway (:8080) → /actuator/health` (Redis `UP`), `401`/`200` en `/api/v1/gateway/ping-auth` y propagación de `X-Correlation-Id` en headers HTTP y logs JSON.
