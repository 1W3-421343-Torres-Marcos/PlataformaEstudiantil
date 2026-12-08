---
name: platform-infra
description: "Especificaciones de API Gateway, Docker Compose, mensajería RabbitMQ, Redis, Judge0, contratos, ADRs y carga k6; usar al configurar infraestructura, borde HTTP/WS o pruebas de carga."
---

# Módulo: platform-infra (Gateway, Infraestructura, Contratos y Calidad)

## Especificaciones técnicas

- **API Gateway (`/gateway`)**: Java 21 + Spring Boot 3.4 + Spring Cloud Gateway.
  - Valida JWT RS256 en el borde (en F0 contra par de claves RSA local de prueba; en F1.2 conmuta por configuración al endpoint JWKS de `ms-iam-config`).
  - Aplica rate-limiting distribuido con Redis, CORS centralizado y timeouts globales por ruta.
  - Limpia headers internos entrantes del cliente (anti-spoofing) e inyecta `X-User-Id`, `X-User-Role`, `X-Correlation-Id` (UUID si no viene) y `X-Gateway-Secret` hacia los microservicios internos.
  - Enruta HTTP REST, SSE (`/api/engagement/notifications/stream`) y WebSockets (`/ws/chat`, `/ws/auctions`).
- **Docker Compose maestro (`/infra/docker-compose.yml`)**:
  - **PostgreSQL 16**: un único contenedor con 6 bases lógicas aisladas y credenciales/roles separados por servicio (`db_iam`, `db_academic`, `db_gamification`, `db_ai` con extensión `pgvector`, `db_engagement`, `db_surveys_anon`).
  - **MongoDB 7**: colecciones/bases lógicas con credenciales aisladas (`ai_transcripts` para `ms-ai`; `chat_social` y `chat_academic` para `ms-engagement`).
  - **Redis 7**: caché `PAR-01..18`, sesiones/tokens 2FA, rate-limiting de Gateway/IA y aceleración opcional de rankings.
  - **RabbitMQ 3.13**: Topic Exchange principal (`codepath.events`), colas por consumidor con colas de reintentos y backoff exponencial (`*.retry`), y Dead Letter Queues (`*.dlq`).
  - **Judge0 CE (`profiles: ["sandbox"]`)**: contenedor sandbox aislado (sin acceso a red interna/externa, límites estrictos de CPU/RAM y timeout de ejecución), encapsulado bajo perfil `sandbox` para no consumir recursos por defecto entre F0.2 y F1.5.
  - **Mailpit**: servidor SMTP local para pruebas de correos transaccionales de alta/padrón.
  - **Datos semilla de demo (`/infra/seed/`, `profiles: ["demo"]`)**: script idempotente con usuarios, cursos `activo`/`draft`, `≥12` alumnos, Golden Set y datos necesarios para validar los 15 puntos del DoD.
- **Observabilidad y Contratos**:
  - Logs JSON estructurados con campo obligatorio `correlationId` (`X-Correlation-Id`).
  - Contratos en `/docs/contracts/openapi/*.yaml` y `/docs/contracts/asyncapi/*.yaml` sincronizados antes de cerrar cada paso.
  - Decisiones arquitectónicas registradas en `/docs/adr/ADR-NNN-*.md`.
- **Pruebas de carga (`RF-NFR-03`)**: scripts `k6` en `/infra/k6/` simulando 120 sesiones concurrentes con picos de tutoría/evaluación IA.

## Reglas de negocio

- **Aislamiento de datos (`RF-NFR-01`)**: ningún microservicio recibe credenciales ni permiso de red hacia la BD o colección de otro servicio; `db_surveys_anon` carece de tablas de usuarios o claves foráneas (`RF-ENC-12`).
- **Seguridad en el borde (`RF-NFR-02`)**: ningún microservicio de negocio se expone directamente al navegador; toda petición externa entra por el Gateway.
- **Ejecución aislada (`RF-DES-03`, `RF-NFR-04`)**: jamás ejecutar código enviado por alumnos dentro de contenedores Spring Boot o FastAPI; todo código pasa por Judge0.
- **Idempotencia en eventos (`RF-NFR-04`)**: todo mensaje publicado en RabbitMQ incluye `event_id` (UUID), `event_type`, `occurred_at`, `correlation_id` y `payload`; los consumidores persisten `event_id` procesado para evitar duplicados.
- **Higiene de secretos**: prohibido versionar `.env`, API keys de LLMs, secreto `break-glass`, credenciales reales o volúmenes locales.

## Archivos que toca

- `/gateway/**`
- `/infra/**` (Docker Compose, scripts SQL de creación de las 6 BDs/roles, configuración Judge0, scripts `k6`)
- `/infra/seed/**` (script idempotente de datos semilla para perfil `demo`)
- `/docs/contracts/openapi/**` y `/docs/contracts/asyncapi/**`
- `/docs/adr/**`
- `/.gitignore`, `/.env.example`, `/CHANGELOG.md`

## Criterios de aceptación

### Fase F0
- [ ] **F0.1** (`RF-NFR-01`, `RF-NFR-04`): `docker compose up` levanta healthy Postgres (6 BDs con usuarios aislados + `pgvector`), MongoDB, Redis, RabbitMQ y Mailpit; Judge0 se valida con `--profile sandbox` y luego queda apagado hasta F1.6; `.gitignore` y `.env.example` protegen secretos.
- [ ] **F0.2** (`RF-NFR-02`): Gateway valida JWT RS256 contra par RSA local de prueba (preparado para switch a JWKS de `ms-iam-config` en F1.2), aplica rate-limit en Redis, configura CORS, limpia headers spoofeados e inyecta `X-User-Id`, `X-User-Role`, `X-Correlation-Id`.
- [ ] **F0.3** (`RF-NFR-04`): Contratos base OpenAPI/AsyncAPI (Topic Exchange, backoff, DLQ, `event_id`) válidos y `ADR-001`..`ADR-003` documentados.
- [ ] **F0.5** (`RF-NFR-02`, `RF-NFR-04`): Smoke test Walking Skeleton (`Frontend → Gateway → /actuator/health` con conectividad Redis) en verde sin microservicios vacíos, con trazabilidad `X-Correlation-Id` en logs JSON y headers de respuesta, y `CHANGELOG.md` creado.

### Fase F4 (DoD y Carga)
- [ ] **F4.5** (`RF-NFR-03`, `RF-NFR-04`, `KPI-01..07`): Script idempotente `/infra/seed/` (perfil `demo` con usuarios, cursos `activo`/`draft`, `≥12` alumnos, Golden Set y datos DoD), auditoría de los 15 puntos del Definition of Done en verde y prueba `k6` a 120 sesiones concurrentes con picos de IA aprobada sin pérdida de mensajes ni saturación de DLQ.

### Fase F6 (Cierre Portfolio)
- [ ] **F6.6** (`RF-NFR-01..10`): Contratos OpenAPI/AsyncAPI congelados, ADRs finales redactados y suite integral + `k6` en verde.
