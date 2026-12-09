# Tablero de Progreso — CodePath

## Estado actual

- **Fase activa**: `F1 en curso (F1.1 completado)`
- **Rama actual**: `feat/F1.1-iam-roles-governance`
- **Último paso completado**: `F1.1 — Roles y Gobierno en ms-iam-config`
- **Próximo paso exacto**: `F1.2 — Auth propio + 2FA TOTP obligatorio + Alta 2 pasos + T&C + GitHub + Switch JWKS`
- **Bloqueos / Deuda técnica**: `Judge0 1.13.1 isolate requiere cgroup v1 en WSL2 (reportó falta de /sys/fs/cgroup/memory/box-1 al ejecutar submission; atender antes de F1.6)`

## Resumen de fases

Estados: `[ ]` pendiente, `[~]` en curso, `[x]` completada.

| ID de fase | Nombre | Estado | % de avance |
| :--- | :--- | :---: | :---: |
| F0 | Infraestructura Base y Walking Skeleton (`v0.1.0-F0`) | [x] | 100% |
| F1 | Identidad, Config y Núcleo Académico (`v0.2.0-F1`) | [~] | 14% |
| F2 | Flujo Distribuido de Economía y Ranking (`v0.3.0-F2`) | [ ] | 0% |
| F3 | Orquestación de IA Resiliente (`v0.4.0-F3`) | [ ] | 0% |
| F4 | Encuestas Anónimas, Notificaciones y Cierre del MVP (`v1.0.0`) | [ ] | 0% |
| F5 | Fase 2 Completa (`v2.0.0`) | [ ] | 0% |
| F6 | Fase 3 y Pulido de Portfolio (`v3.0.0`) | [ ] | 0% |

---

## F0 — Infraestructura Base y Walking Skeleton (`v0.1.0-F0`)

*Objetivo usable*: Entorno contenerizado completo levantando healthy, API Gateway validando borde, contratos base listos y shell Angular compilando con i18n y `DesktopOnlyGuard`.

- [x] **F0.1** — Configurar `.env.example`, ajustar `.gitignore` si aplica y crear Docker Compose maestro (Postgres 6 BDs + `pgvector`, MongoDB, Redis, RabbitMQ, Mailpit, y Judge0 bajo `profiles: ["sandbox"]`) | Módulos/archivos: `platform-infra`, `/infra`, `.gitignore`, `.env.example` | IDs: `RF-NFR-01`, `RF-NFR-04` | Hecho: Contenedores base healthy, 6 BDs con usuarios aislados y Judge0 validado con `--profile sandbox` antes de apagarse hasta F1.6.
- [x] **F0.2** — Crear API Gateway (Spring Cloud Gateway) con validación JWT RS256 (par RSA local de prueba preparado para JWKS de `ms-iam-config` en F1.2), rate-limiting Redis, CORS, `X-Correlation-Id` y headers internos | Módulos/archivos: `platform-infra`, `/gateway` | IDs: `RF-NFR-02` | Hecho: Gateway rutea, rechaza JWT inválido (401), valida `200` con RSA local, aplica rate-limit y propaga `X-Correlation-Id`.
- [x] **F0.3** — Definir contratos base OpenAPI/AsyncAPI (topología RabbitMQ: Topic Exchange, retries backoff, DLQ, `event_id`) y ADRs iniciales (`ADR-001`..`ADR-003`) | Módulos/archivos: `platform-infra`, `/docs/contracts`, `/docs/adr` | IDs: `RF-NFR-04` | Hecho: Especificaciones OpenAPI/AsyncAPI válidas por linter y ADRs revisados.
- [x] **F0.4** — Crear shell Angular + Tailwind CSS + `ngx-translate` (`es.json` sin literales embebidos) + `DesktopOnlyGuard` + layout base | Módulos/archivos: `frontend-shell`, `/frontend`, `docs/design.md` | IDs: `RF-NFR-05`, `RF-NFR-06`, `RF-NFR-07`, `RF-NFR-07b` | Hecho: App compila, 0 literales hardcodeados y `DesktopOnlyGuard` muestra aviso explícito en viewport móvil.
- [x] **F0.5** — Ejecutar prueba Walking Skeleton end-to-end (`Frontend → Gateway → /actuator/health` con conectividad Redis) verificando `X-Correlation-Id` en logs y headers, y crear `CHANGELOG.md` inicial | Módulos/archivos: `platform-infra`, `frontend-shell`, `CHANGELOG.md` | IDs: `RF-NFR-02`, `RF-NFR-04` | Hecho: Smoke test verde (`Frontend → Gateway → /actuator/health` + Redis `UP`) sin microservicios vacíos y con `X-Correlation-Id` en logs y headers.

## F1 — Identidad, Config y Núcleo Académico (`v0.2.0-F1`)

*Objetivo usable*: Alta segura con 2FA, gestión de parámetros `PAR-01..18`, padrón de curso, creación de cursos/roadmaps lineales y resolución de desafíos en IDE Monaco + Judge0.

- [x] **F1.1** — Implementar roles (`ADMIN`/`PROFESOR`/`ALUMNO`), bloqueo incondicional último `ADMIN`, baja reforzada (password+2FA+username) y CLI `break-glass` server-side | Módulos/archivos: `ms-iam-config`, `/services/ms-iam-config` | IDs: `RF-ROL-01..06` | Hecho: Tests prueban bloqueo con 1 `ADMIN`, rechazo sin 3 factores y recuperación CLI auditada.
- [ ] **F1.2** — Implementar Auth propio + 2FA TOTP obligatorio, alta en 2 pasos (elegibilidad + activación), T&C 4 puntos, vinculación GitHub y visibilidad | Módulos/archivos: `ms-iam-config`, `/services/ms-iam-config` | IDs: `RF-NFR-02`, `RF-USR-01..08`, `RF-NFR-09` | Hecho: Flujo registro→activación→2FA→T&C→JWT RS256 validado en verde con tests de integración.
- [ ] **F1.3** — Implementar catálogo global `PAR-01..18` (vigencia hacia adelante), caché Redis, evento `config.parameter.updated`, preferencias e auditoría | Módulos/archivos: `ms-iam-config`, `/services/ms-iam-config`, `/docs/contracts` | IDs: `RF-CFG-01..06`, `PAR-01..18`, `RF-NFR-01`, `RF-NFR-07`, `RF-NFR-10` | Hecho: Cambio de `PAR-*` invalida Redis, publica evento, queda auditado y no recalcula histórico.
- [ ] **F1.4** — Implementar padrón por curso (CRUD + carga masiva acumulativa), código invitación regenerable, validación pendiente y excepciones auditadas | Módulos/archivos: `ms-academic`, `/services/ms-academic` | IDs: `RF-USR-05b..05i` | Hecho: Carga CSV reporta errores sin abortar, alumnos fuera de padrón bloqueados y excepción auditada.
- [ ] **F1.5** — Implementar cursos desde templates, ciclo `draft → activo → archivado` (hooks bloqueantes REST) y roadmaps lineales desbloqueados por XP | Módulos/archivos: `ms-academic`, `/services/ms-academic` | IDs: `RF-CUR-01..09`, `PAR-08` | Hecho: Transiciones respetan validaciones bloqueantes y sección siguiente abre al superar umbral XP.
- [ ] **F1.6** — Implementar desafíos teóricos y prácticos (dificultad, obligatoriedad, reintentos `0..PAR-13`) e integración sandbox Judge0 | Módulos/archivos: `ms-academic`, `/services/ms-academic`, `/infra` | IDs: `RF-DES-01..08`, `RF-REC-04`, `PAR-13` | Hecho: Código alumno se ejecuta aislado en Judge0 y publica `challenge.submitted/completed/failed`.
- [ ] **F1.7** — Integrar vistas Angular de F1 (Auth/2FA, panel `PAR-*`, padrón, cursos/roadmap lineal e IDE Monaco conectado a Judge0) | Módulos/archivos: `frontend-shell`, `/frontend` | IDs: `RF-NFR-05..07`, `RF-DES-01..08` | Hecho: Flujo completo docente crea curso/desafío → alumno resuelve en Monaco y aprueba tests Judge0.

## F2 — Flujo Distribuido de Economía y Ranking (`v0.3.0-F2`)

*Objetivo usable*: Economía aislada por curso vía eventos idempotentes, vidas con pool de recuperación, ranking P90/P10 con desempate y cierre académico exportable.

- [ ] **F2.1** — Implementar billetera Ledger inmutable aislada por `course_id`, consumo idempotente (`event_id`) y cálculo de XP/monedas | Módulos/archivos: `ms-gamification`, `/services/ms-gamification`, `/docs/contracts` | IDs: `RF-REC-01..03`, `PAR-01`, `PAR-03`, `PAR-04` | Hecho: Reenvío duplicado de evento no duplica saldo; saldos estrictamente aislados por curso.
- [ ] **F2.2** — Implementar vidas vigentes (`PAR-12`), contador histórico `vidas_perdidas_historicas` y pool obligatorio de recuperación de vida | Módulos/archivos: `ms-gamification`, `ms-academic` | IDs: `RF-REC-04`, `RF-REC-06`, `RF-RNK-05`, `RF-RNK-12`, `PAR-12` | Hecho: Al llegar a 0 vidas solo habilita pool aleatorio no resuelto y recupera exactamente 1 vida sin borrar historial.
- [ ] **F2.3** — Implementar niveles cosméticos (hasta 10, `PAR-09` o custom) y ranking por curso con enmascaramiento, P90/P10 (≥10 alumnos) y desempate en cascada | Módulos/archivos: `ms-gamification`, `/services/ms-gamification` | IDs: `RF-NIV-01..05`, `RF-RNK-01..11`, `PAR-09` | Hecho: Ranking oculta identidades fuera top/bottom 3, valida regla ≥10 alumnos y desempata en 3 niveles.
- [ ] **F2.4** — Implementar cierre académico manual exportable (`promocionado`/`regular`/`no_regular`/`abandono`), evento `course.grades.confirmed` y validación de archivo | Módulos/archivos: `ms-gamification`, `ms-academic` | IDs: `RF-RNK-10`, `RF-RNK-12..13`, `RF-CUR-08b` | Hecho: Curso no archiva sin notas confirmadas; exportación docente genera resumen íntegro.
- [ ] **F2.5** — Integrar vistas Angular de economía, pool de recuperación, ranking (habilitado en móvil) y cierre docente | Módulos/archivos: `frontend-shell`, `/frontend` | IDs: `RF-NFR-05..06`, `RF-RNK-01..13` | Hecho: Alumno consulta ranking en móvil; cierre docente bloqueado en móvil por `DesktopOnlyGuard`.

## F3 — Orquestación de IA Resiliente (`v0.4.0-F3`)

*Objetivo usable*: Tutor multi-LLM anti-fuga, evaluador separado calibrado con Golden Set bloqueante, cola diferida ante caídas de proveedor y apelaciones docentes.

- [ ] **F3.1** — Implementar `ms-ai`: capa multi-LLM (LiteLLM), asignación global por función por `ADMIN` (auditada), rate-limit Redis y transcripciones MongoDB | Módulos/archivos: `ms-ai`, `/services/ms-ai`, `/docs/contracts` | IDs: `RF-IA-01..03`, `RF-IA-11`, `RF-IA-22..26`, `RF-IA-35` | Hecho: Cambio de proveedor sin cambiar código; transcripciones + metadata persistidas en `ai_transcripts`.
- [ ] **F3.2** — Implementar Tutor por niveles de riesgo, perímetro temático, anti-jailbreak silencioso (con incidente docente) y filtro anti-fuga `tree-sitter` > `PAR-11` | Módulos/archivos: `ms-ai`, `/services/ms-ai` | IDs: `RF-IA-04..10`, `RF-IA-19..21`, `PAR-11` | Hecho: Suite `pytest` verifica bloqueo de solución (>70% AST/texto), regeneración y alerta docente por jailbreak.
- [ ] **F3.3** — Implementar Evaluador separado (modelo único activo, rúbrica versionada 30/25/20/15/10, anti prompt-injection) y modificador `PAR-05` en `ms-gamification` | Módulos/archivos: `ms-ai`, `ms-gamification` | IDs: `RF-IA-12..18`, `RF-IA-25`, `PAR-05` | Hecho: Evaluación guarda `model_id`/`model_version`/`rubric_version`, expone 5 dimensiones y ajusta XP ±20%.
- [ ] **F3.4** — Implementar Golden Set 2 niveles (plataforma `PAR-14` + calibración por curso), bloqueo `draft → activo` sin override y alerta pre-inicio | Módulos/archivos: `ms-ai`, `ms-academic` | IDs: `RF-IA-28..33`, `RF-IA-36`, `RF-IA-36b`, `RF-CUR-08b`, `PAR-14` | Hecho: `ms-academic` rechaza activar curso sin calibración aprobada incluso para `ADMIN`.
- [ ] **F3.5** — Implementar resiliencia ante caída de Tutor (score neutro) y Evaluador (reintentos/DLQ RabbitMQ bloqueando archivo) + apelaciones con override auditado | Módulos/archivos: `ms-ai`, `ms-academic`, `ms-gamification` | IDs: `RF-IA-18`, `RF-IA-27`, `RF-IA-34`, `RF-NFR-04` | Hecho: Caída simulada de LLM no impide entrega; diferido bloquea archivo hasta procesarse y override recalcula XP.
- [ ] **F3.6** — Integrar UI Angular de Tutor en IDE, transparencia de rúbrica, apelaciones y consola `ADMIN`/docente de modelos y calibración | Módulos/archivos: `frontend-shell`, `/frontend` | IDs: `RF-IA-01..36b` | Hecho: Demo end-to-end: calibración → activación → asistencia sin fuga → evaluación transparente → apelación.

## F4 — Encuestas Anónimas, Notificaciones y Cierre del MVP (`v1.0.0`)

*Objetivo usable*: MVP completo en producción local, encuestas anónimas estructurales, KPIs 01-07, notificaciones SSE/email, auditoría DoD y prueba de carga a 120 sesiones.

- [ ] **F4.1** — Implementar encuestas CSAT 5★ (3 dimensiones, "prefiero no responder", gate de nota final) con desacoplamiento por cola/lotes hacia `db_surveys_anon` | Módulos/archivos: `ms-engagement`, `/services/ms-engagement`, `/docs/contracts` | IDs: `RF-ENC-01..06`, `RF-ENC-08..13`, `PAR-18` | Hecho: Verificación en BD demuestra cero FK/user_id/timestamp exacto en `db_surveys_anon`.
- [ ] **F4.2** — Implementar agregación automática de `KPI-01..07` y visibilidad docente condicionada a cierre y `≥ PAR-18` respuestas | Módulos/archivos: `ms-engagement`, `/services/ms-engagement` | IDs: `RF-ENC-10..11`, `KPI-01..07`, `PAR-18` | Hecho: Docente no ve resultados con <5 respuestas; "prefiero no responder" fuera de denominador pero reportada.
- [ ] **F4.3** — Implementar motor de notificaciones plantilla+trigger RabbitMQ, personalización docente, campana in-app SSE y mails transaccionales de alta/padrón | Módulos/archivos: `ms-engagement`, `/services/ms-engagement` | IDs: `RF-NOT-01..05`, `RF-USR-05i` | Hecho: Campana SSE actualiza badge en tiempo real y Mailpit recibe correos solo del ciclo de alta/validación.
- [ ] **F4.4** — Integrar UI Angular de encuestas CSAT, dashboard KPIs y campana SSE (móvil habilitado) validando `DesktopOnlyGuard` e i18n | Módulos/archivos: `frontend-shell`, `/frontend` | IDs: `RF-NFR-05..07b`, `RF-ENC-01..13`, `RF-NOT-01..05` | Hecho: Gate bloquea nota final hasta completar/declinar encuesta; 100% strings en `es.json`.
- [ ] **F4.5** — Crear script idempotente de datos semilla para demo (`/infra/seed/`, perfil `demo` en Docker con usuarios, cursos activo/draft, ≥12 alumnos, Golden Set y datos DoD), auditar los 15 puntos del Definition of Done (Sección 19) y ejecutar benchmark `k6` a 120 sesiones concurrentes con picos de IA | Módulos/archivos: `platform-infra`, `/infra`, `/infra/seed` | IDs: `RF-NFR-03`, `RF-NFR-04`, `KPI-01..07` | Hecho: Perfil `demo` carga semilla idempotente, 15/15 criterios DoD en verde y reporte `k6` estable a 120 sesiones concurrentes sin fuga de memoria ni colas bloqueadas.

## F5 — Fase 2 Completa (`v2.0.0`)

*Objetivo usable*: Onboarding interactivo completo, editor visual de roadmaps, tienda de equipamiento e insignias, moderador IA, auditoría 10% y chat interno con purga social.

- [ ] **F5.1** — Implementar Guided Tour obligatorio (general + por rol: Git precargado / carga de desafío), recompensa real con tour de canje y tours adicionales | Módulos/archivos: `ms-academic`, `ms-gamification`, `frontend-shell` | IDs: `RF-TUR-01..05` | Hecho: Usuario nuevo bloqueado hasta completar tour; recibe recompensa real y completa tour de canje.
- [ ] **F5.2** — Implementar editor gráfico de roadmaps (`@foblex/flow`) con asistencia de buenas prácticas y desbloqueo por insignia/desafío/fecha | Módulos/archivos: `ms-academic`, `frontend-shell` | IDs: `RF-CUR-04..07` | Hecho: Docente arma grafo visual con múltiples condiciones de desbloqueo y valida en curso activo.
- [ ] **F5.3** — Implementar insignias cosméticas destacables, equipamiento consumible mecánico (escudo) y compra directa en curso | Módulos/archivos: `ms-gamification`, `frontend-shell` | IDs: `RF-REC-05`, `RF-INT-01..03`, `PAR-06`, `PAR-07` | Hecho: Compra debita monedas del mismo curso; escudo evita pérdida de vida al agotar reintentos.
- [ ] **F5.4** — Implementar Agente Moderador sincrónico en `ms-ai` (severidad + convivencia/integridad/base64) y reescritura en pantalla para encuestas 1★/5★ | Módulos/archivos: `ms-ai`, `ms-engagement`, `frontend-shell` | IDs: `RF-ENC-07`, `RF-CHT-09..12` | Hecho: Comentario ofensivo/base64 bloqueado sin revelar heurísticas y exige reescritura sin apelación en encuestas.
- [ ] **F5.5** — Implementar muestreo automático de auditoría humana de IA (`PAR-10` 10%, priorizando bordes P90) con bandeja de revisión | Módulos/archivos: `ms-ai`, `ms-gamification`, `frontend-shell` | IDs: `RF-IA-16..18`, `PAR-10` | Hecho: Muestreo selecciona 10% priorizando alumnos cerca de P90 y permite auditoría trazable.
- [ ] **F5.6** — Implementar Chat interno WebSocket (grupal/1:1, texto enriquecido/hilos/citas, sin adjuntos), moderación + apelación y purga física social con retención por reporte | Módulos/archivos: `ms-engagement`, `ms-ai`, `frontend-shell` | IDs: `RF-CHT-01..14`, `RF-NFR-05..06` | Hecho: Al archivar curso, `chat_social` se purga físicamente preservando reportados/media-alta ±1 mensaje; `chat_academic` se conserva.

## F6 — Fase 3 y Pulido de Portfolio (`v3.0.0`)

*Objetivo usable*: Ecosistema completo Fase 3 (subastas, RAG, desafíos LLM, roadmaps compartidos, modo examen, drift/retención 5 años) y cierre integral de portfolio.

- [ ] **F6.1** — Implementar subastas por curso en `ms-gamification` + WS (bloqueo atómico de monedas, sin retiro/reducción, cierre/cancelación) y vista móvil | Módulos/archivos: `ms-gamification`, `frontend-shell` | IDs: `RF-INT-04..06`, `RF-NFR-05..06` | Hecho: Pujas concurrentes no generan saldo negativo; ganador paga y perdedores recuperan bloqueo automáticamente.
- [ ] **F6.2** — Implementar RAG pedagógico sobre material del curso (`pgvector`) y menciones `@agente` en chat grupal conservadas en `chat_academic` | Módulos/archivos: `ms-ai`, `ms-engagement`, `frontend-shell` | IDs: `RF-IA-08`, `RF-CHT-05`, `RF-CHT-08` | Hecho: `@agente` responde fundamentado en material indexado del curso sin entregar soluciones y queda en `chat_academic`.
- [ ] **F6.3** — Implementar desafíos personalizados generados por LLM (sin límite de reintentos ni vidas, solo XP `PAR-02`, nunca monedas) | Módulos/archivos: `ms-ai`, `ms-academic`, `ms-gamification`, `frontend-shell` | IDs: `RF-DES-05`, `PAR-02` | Hecho: Desafío LLM otorga solo XP `PAR-02`, nunca descuenta vidas ni acredita monedas.
- [ ] **F6.4** — Implementar roadmaps compartidos entre profesores con moderación y Modo Examen sincrónico con ventana horaria | Módulos/archivos: `ms-academic`, `frontend-shell` | IDs: `RF-CUR-03`, `RF-EXA-01` | Hecho: Roadmap compartido requiere aprobación; entregas fuera de ventana de examen son rechazadas.
- [ ] **F6.5** — Implementar detección de drift (`PAR-15`, señalización de cohortes multi-modelo) + retención 5 años (`PAR-16`/`PAR-17`), anonimización PII y `tombstones` | Módulos/archivos: `ms-ai`, `ms-iam-config`, `ms-academic`, `ms-engagement` | IDs: `RF-IA-32`, `RF-IA-33`, `RF-NFR-01`, `RF-NFR-10`, `PAR-15..17` | Hecho: Alerta a `PAR-17`, silencio conserva, anonimización cubre mapa PII completo y `tombstones` bloquean resurrección en restore.
- [ ] **F6.6** — Redactar ADRs finales en `/docs/adr`, congelar OpenAPI/AsyncAPI, correr suite integral + `k6` final y pulir documentación de portfolio | Módulos/archivos: `platform-infra`, `/docs/adr`, `/docs/contracts`, `docs/readme.md` | IDs: `RF-NFR-01..10` | Hecho: Todos los tests en verde, contratos sincronizados y repo listo para publicación de portfolio.

---

## Registro de avance

| Fecha | Paso | Qué se completó (incluyendo IDs RF/PAR/KPI) | Evidencia de verificación (tests/demo) | Rama / Commit | Próximo paso |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 2026-12-07 | Doc-0 | Estructura de carpetas del monorepo, `.gitignore` y documentación modular base (`AGENTS.md`, `docs/readme.md`, `docs/plan.md`, `docs/design.md`, 7 `SKILL.md`) cubriendo trazabilidad `RF-*`, `PAR-01..18` y `KPI-01..07` | Verificación de estructura, frontmatter YAML, checkboxes y límite `< 6 KB` de `AGENTS.md` | `main → develop` (commit inicial) | `F0.1` |
| 2026-12-07 | F0.1 | `.gitattributes` (LF), `.env.example`, `/infra/docker-compose.yml` maestro (Postgres 6 BDs aisladas + `pgvector`, MongoDB aislado, Redis, RabbitMQ Topic/retry/DLQ, Mailpit y Judge0 `1.13.1` bajo `profiles: ["sandbox"]`), scripts init (`init-databases.sh`, `init-mongo.js`, `init-definitions.sh`) y `/infra/scripts/verify-infra.ps1` | `verify-infra.ps1` → `[PASS]` (9/9 healthy con `--profile sandbox`, aislamiento Postgres/Mongo probado, Redis `PONG`, RabbitMQ exchanges/colas, Mailpit `v1.34.1`, Judge0 `/about` `1.13.1`, perfil `sandbox` detenido dejando 5 base healthy) | `infra/F0.1-docker-compose-base → develop` | `F0.2` |
| 2026-12-08 | F0.2 | API Gateway (`/gateway`: Spring Cloud Gateway + Java 21, JWT RS256 dual con RSA local y switch JWKS para F1.2, `CorrelationIdFilter` + Micrometer `ContextRegistry` `ThreadLocalAccessor`, `AntiSpoofingHeadersFilter`, `InternalHeadersGatewayFilter`, CORS, RateLimiter Redis, logs JSON, `/actuator/health` con `show-details=never` / `always` en `dev`, `Dockerfile`) y `/infra/scripts/gen-dev-keys.ps1` | `mvn test` → `9/9` en verde (`GatewaySecurityAndHeadersTest`, `GatewayDevProfileHealthTest`, `InternalHeadersGatewayFilterTest`, `RateLimitKeyResolverTest`) + prueba en vivo (`ACTUATOR_STATUS=UP`, `REDIS_STATUS=UP`, `401` sin JWT, `200` con RSA local, `X-Correlation-Id` en header y log JSON) | `feat/F0.2-api-gateway → develop` | `F0.3` |
| 2026-12-08 | F0.3 | Contratos base OpenAPI 3.1 (`/docs/contracts/openapi/gateway.yaml` + plantillas `iam-config`, `academic`, `gamification`, `ai`, `engagement`), contrato AsyncAPI 2.6.0 (`platform-events.yaml` con `codepath.events`/`.retry`/`.dlx` y `EventEnvelope` `event_id`), ruleset `.spectral.yaml` y ADRs iniciales (`ADR-001`..`ADR-003`) | `@redocly/cli lint` (6 OpenAPI: `0` errores, `0` warnings) y `@stoplight/spectral-cli lint` (`platform-events.yaml`: `0` errores, `0` warnings) | `docs/F0.3-contracts-adrs → develop` | `F0.4` |
| 2026-12-08 | F0.4 | Shell Angular 19 (`/frontend`, Node `22.23.5` LTS) + Tailwind CSS 3.4 (tokens `docs/design.md`) + `@ngx-translate` (`es.json` sin literales) + `lucide-angular` + `ViewportService` + `desktopOnlyGuard` (`< 1024px`) + `DesktopOnlyBannerComponent` + `correlationIdInterceptor` + `AppShellComponent` + vistas `/dashboard` y `/workspace` | `ng build` producción en verde (`297.60 kB`) + `ng test --watch=false --browsers=ChromeHeadless` (`6/6 SUCCESS`: `desktopOnlyGuard`, `correlationIdInterceptor`, `DesktopOnlyBannerComponent`, `AppComponent`) | `feat/F0.4-frontend-shell → develop` | `F0.5` |
| 2026-12-08 | F0.5 | Proxy Angular (`/frontend/proxy.conf.json`), script Walking Skeleton `/infra/scripts/smoke-f0.ps1`, `/CHANGELOG.md` (`v0.1.0-F0`) y cierre de criterios F0 en `SKILL.md` | `smoke-f0.ps1` en verde (`Frontend :4200 → Gateway :8080 → /actuator/health` `UP` + Redis `UP`, `401`/`200` `/ping-auth` con JWT RS256 local y `X-Correlation-Id` en headers y logs JSON) | `infra/F0.5-walking-skeleton-e2e → develop / main (v0.1.0-F0)` | `/plan F1` (`F1.1`) |
| 2026-12-09 | F1.1 | Servicio `/services/ms-iam-config` (Spring Boot 3.4 / Java 21, Flyway `V1` en `db_iam`, `GatewayAuthFilter` + logs JSON `correlationId`), roles planos (`ADMIN`/`PROFESOR`/`ALUMNO`), seeder `ADMIN` inicial desde `.env`, cifrado AES-256-GCM de secretos TOTP (`TotpSecretCryptoService`), gobierno `ADMIN` (anti auto-eliminación, bloqueo transaccional `FOR UPDATE` del último `ADMIN`, baja lógica con triple confirmación password+TOTP+username) y CLI server-side `break-glass` auditado con alerta `admin.security.alert` (`RF-ROL-01..06`, `RF-NFR-01`) | `mvn test` en verde (`9/9`: `AdminGovernanceIntegrationTest` con PostgreSQL 16 Testcontainers + concurrencia `FOR UPDATE`, `TotpServiceTest`, `TotpSecretCryptoServiceTest`) | `feat/F1.1-iam-roles-governance` | `F1.2` |
