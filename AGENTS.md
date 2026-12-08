# Reglas del Proyecto — Plataforma Estudiantil (CodePath)

Reglas `always_on`. Detalle por módulo solo en `.agent/skills/<modulo>/SKILL.md` (cargar únicamente el módulo activo). Ver `docs/readme.md`, `docs/plan.md` y `docs/design.md`.

## Stack y arquitectura

- **Monorepo**: `/gateway`, `/services/*`, `/frontend`, `/infra`, `/docs`.
- **Borde**: `/gateway` (Java 21 + Spring Cloud Gateway) valida JWT RS256, rate-limit Redis, CORS y headers internos.
- **Core Java** (`ms-iam-config`, `ms-academic`, `ms-gamification`, `ms-engagement`): Java 21 + Spring Boot 3.4 + Maven + JUnit 5/Mockito.
- **IA** (`ms-ai`): Python 3.12 + FastAPI + LiteLLM + `tree-sitter` + `pytest`.
- **Frontend** (`/frontend`): Angular 19 + TS + Tailwind 3.4 + Monaco + `@foblex/flow` + `ngx-translate` (MVP `es`) + SSE/WS.
- **Datos (Database-per-Service)**: PostgreSQL 16 con 6 BDs y credenciales aisladas (`db_iam`, `db_academic`, `db_gamification`, `db_ai`+`pgvector`, `db_engagement`, `db_surveys_anon`); MongoDB 7 (`ai_transcripts`, `chat_social`, `chat_academic` aisladas); Redis 7; RabbitMQ 3.13 (Topic Exchange, backoff, DLQ, `event_id`).
- **Sandbox/QA**: Judge0 CE Docker, `/docs/contracts` (OpenAPI/AsyncAPI), `/docs/adr`, `k6` (120 sesiones).
- **Por qué**: aislamiento PII/anonimato (`db_surveys_anon`), resiliencia LLM vía colas, Java+Python por dominio y práctica distribuida real.

## Supuestos clave

- **Marca/paquete**: `CodePath` (`com.codepath.*`), parametrizable vía i18n y `docs/design.md`.
- **Versiones**: Java 21/Boot 3.4, Python 3.12/FastAPI, Angular 19/Tailwind 3.4, PG 16, Mongo 7, Redis 7, RabbitMQ 3.13.
- **Auth interna**: JWT RS256 (JWKS `ms-iam-config`); Gateway inyecta `X-User-Id`, `X-User-Role`, `X-Correlation-Id`, `X-Gateway-Secret` en red privada.
- **UI/Mail**: `@foblex/flow` en roadmaps; Mailpit SMTP local vía env.
- **Inter-servicio**: RabbitMQ por defecto; REST corto solo en bloqueos (`draft→activo`, `activo→archivado`, moderación).

## Las 5 decisiones inamovibles y lo que NUNCA hacer

1. La IA nunca entrega la solución final ni fragmentos resueltos; solo guía por razonamiento (`RF-IA-04`, `RF-IA-19`).
2. Las encuestas son 100% anónimas como propiedad estructural del modelo de datos, no por permisos de visualización (`RF-ENC-04`, `RF-ENC-12`).
3. No existe borrado físico (hard delete) de producción académica ni entidades del dominio; toda baja es lógica (`RF-NFR-01`), siendo el chat social entre alumnos la única excepción de purga física al archivar el curso (`RF-CHT-08`).
4. Un curso no puede pasar de `draft` a `activo` sin calibración aprobada del evaluador de IA (ni sin padrón cargado), y no existe override ni de `ADMIN` (`RF-IA-36`, `RF-CUR-08b`).
5. Las recompensas obtenidas en un curso solo se usan dentro de ese mismo curso, sin excepción (`RF-REC-01`).

**Prohibido al agente**: consultar/unir BDs o colecciones ajenas; ejecutar código alumno fuera de Judge0; hardcodear strings UI (`RF-NFR-07`); commitear directo a `main`; versionar `.env`, API keys, credenciales, secreto `break-glass` o volúmenes Docker; escribir código sin plan aprobado o leer skills ajenas.

## Convenciones y trazabilidad

- Trazar IDs `RF-ÁREA-NN`, `PAR-NN`, `KPI-NN` en `SKILL.md`, OpenAPI/AsyncAPI, commits y criterios.
- Java: capas/hexagonal liviana, `record`, Flyway, logs JSON con `X-Correlation-Id`.
- Python: `pydantic` v2, `async/await`, Alembic, `pytest` con mocks LLM.
- Angular: standalone, signals/RxJS, tokens `docs/design.md`. RabbitMQ: idempotencia por `event_id`.

## Estrategia de Git y SemVer

- **Ramas**: `main` (estable/verde), `develop` (fase), trabajo `feat/F<fase>.<paso>-<desc-corta>`, `fix/...`, `docs/...`, `infra/...` (paso→`develop`, fase→`main`).
- **Commits**: `<tipo>(<scope>): <desc> [F<X>.<Y>] [RF-...]` (`feat|fix|refactor|test|docs|chore|ci`; scopes `gateway|ms-iam|ms-academic|ms-gamification|ms-ai|ms-engagement|frontend|infra|contracts|plan`).
- **Tags SemVer en `main`**: `v0.1.0-F0`, `v0.2.0-F1`, `v0.3.0-F2`, `v0.4.0-F3`, `v1.0.0` (F4 MVP), `v2.0.0` (F5), `v3.0.0` (F6). Actualizar `CHANGELOG.md` por fase. Mantener `.gitignore` y `.env.example`.

## Protocolo de trabajo

1. Cuando el usuario use `/plan` o pida planificar una fase o paso (ej: `"/plan F1"`), el agente DEBE:
   a. Leer esa fase en `docs/plan.md` y las skills de los módulos involucrados (solo esas).
   b. Generar el artefacto nativo de Antigravity: Implementation Plan + Task List, con diagramas cuando aporten (arquitectura, flujos, modelo de datos). No responder con un plan en texto plano en el chat.
   c. Detenerse y esperar la aprobación del usuario. No escribir código antes.
2. Al ejecutar, trabajar paso por paso siguiendo la Task List aprobada.
3. Al terminar CADA paso, y antes de continuar con el siguiente, ejecutar el cierre procedural en orden: validar pruebas en verde, sincronizar contratos/ADRs si corresponde, y actualizar en `docs/plan.md` el bloque "Estado actual", los checkboxes, la tabla de resumen (estado y %) y una nueva fila en "Registro de avance".
4. Al terminar una fase, marcar los criterios de aceptación en los `SKILL.md` de los módulos involucrados, actualizar `CHANGELOG.md`, resumir qué quedó usable y preparar el merge a `main` con su Git Tag SemVer.
5. Leer solo la skill del módulo que se está tocando. No cargar documentación de otros módulos.
6. Control de versiones obligatorio: antes de empezar una fase o paso, verificar estar en la rama correspondiente (nunca commitear directo a `main`). Al finalizar cada paso y actualizar `docs/plan.md`, proponer el comando de commit en formato Conventional Commits (esperando confirmación del usuario antes de ejecutar `git commit` o `git push`, salvo indicación contraria). Al integrar un paso (`F*.X`) en `develop` previa confirmación del usuario: hacer `git merge --no-ff` en `develop`, pushear únicamente `develop` a `origin` (no pushear la rama temporal salvo pedido explícito de PR) y borrar la rama temporal local con `git branch -d <rama>`. Nunca eliminar `main` ni `develop`.
