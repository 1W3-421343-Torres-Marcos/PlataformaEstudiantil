---
name: ms-engagement
description: "Especificaciones de encuestas CSAT anónimas, KPIs 01-07, notificaciones SSE/email y chat interno WebSocket; usar al trabajar en ms-engagement, db_engagement, db_surveys_anon o colecciones de chat."
---

# Módulo: ms-engagement (Encuestas Anónimas, KPIs, Notificaciones y Chat)

## Especificaciones técnicas

- **Stack**: Java 21 + Spring Boot 3.4 + Maven + Flyway + JUnit 5/Mockito.
- **Almacenamiento propio**:
  - PostgreSQL `db_engagement` (cumplimiento de encuestas, agregaciones `KPI-01..07`, plantillas/historial de notificaciones, reportes/apelaciones de chat).
  - PostgreSQL `db_surveys_anon` (credenciales físicas y pool de conexión separados; contiene exclusivamente respuestas anónimas sin `user_id`, FK ni timestamp exacto).
  - MongoDB: colecciones estrictamente aisladas `chat_social` (alumno-alumno) y `chat_academic` (alumno-profesor y menciones `@agente`).
- **Canales**: SSE para campana in-app; WebSockets/STOMP para chat interno (F2/F3); SMTP (Mailpit local) solo para alta y padrón; cliente REST sincrónico hacia Moderador de `ms-ai`.
- **Eventos RabbitMQ**:
  - Consume: `user.activation.requested`, `course.enrollment.validated`, `course.enrollment.pending`, `course.enrollment.exception_granted`, `challenge.published`, `course.archived`, `ranking.zone.changed`, `ai.jailbreak.detected`, `retention.warning.due`, `retention.anonymization.executed`, y cola interna de ingestión diferida/desordenada de respuestas de encuesta hacia `db_surveys_anon`.
  - Publica: `survey.completed`, `chat.message.reported`.

## Reglas de negocio

### Encuestas CSAT y Anonimato Estructural (`RF-ENC-01..13`, `KPI-01..07`, `PAR-18`)
- Escala 5 estrellas (sin NPS) en 3 dimensiones: curso y contenido al cierre; plataforma a los 30 días y por período.
- Sin recompensas asociadas; es obligatoria pero ofrece opción explícita `"prefiero no responder"` (excluida del denominador de los KPIs, pero reportada su cantidad).
- **Gate académico**: bloquea la visualización del resultado académico final del alumno hasta completar o declinar la encuesta.
- **Extremos 1★ o 5★ (`RF-ENC-07`)**: comentario obligatorio validado sincrónicamente por el Moderador de `ms-ai`; si es bloqueado, exige reescritura en pantalla **sin apelación posible** para no romper el anonimato.
- **Anonimato estructural (`RF-ENC-12`)**: `db_engagement` registra únicamente `(user_id, survey_period_id, status: COMPLETED|DECLINED)`. La respuesta anónima se encola en RabbitMQ y un worker la inserta en `db_surveys_anon` en lotes desordenados sin identificador de usuario ni timestamp exacto (solo ventana/lote).
- **Visibilidad y KPIs (`RF-ENC-10..11`, `PAR-18`)**: resultados visibles al `PROFESOR` solo tras el cierre del curso y únicamente si existen `≥ PAR-18` (`5`) respuestas; cálculo automático de `KPI-01` a `KPI-07`.

### Notificaciones (`RF-NOT-01..05`, `RF-USR-05i`)
- Motor extensible `plantilla + trigger` suscripto a eventos de RabbitMQ.
- Permite personalización docente del mensaje al lanzar desafíos.
- Campana in-app con contador badge vía SSE en tiempo real.
- **Regla de correo electrónico**: envío de emails transaccionales **únicamente** para el ciclo de alta/validación y padrón (`RF-USR-05i`).

### Chat Interno — Fase 2/3 (`RF-CHT-01..14`, `PAR-16`)
- Canales grupales de curso y mensajes 1:1 vía WebSockets; únicamente texto enriquecido con hilos y citas (prohibidos archivos adjuntos e imágenes).
- Reglas de envío y visibilidad diferenciadas por rol y estado del curso (`archivado` bloquea escritura).
- **Moderación previa obligatoria**: todo mensaje pasa sincrónicamente por el Moderador de `ms-ai` antes de entregarse; si es bloqueado, el autor puede iniciar apelación hacia el `PROFESOR`.
- **Retención diferenciada (`RF-CHT-08`)**:
  - `chat_social` (alumno-alumno): se **purga físicamente** al recibir `course.archived`, excepto mensajes reportados o bloqueados con severidad `media`/`alta` junto a sus mensajes inmediatamente anterior y posterior (`±1`) hasta resolver el incidente (+ registro en `tombstones` al purgar).
  - `chat_academic` (alumno-profesor y menciones `@agente`): se conserva durante `PAR-16` (`5` años).

## Archivos que toca

- `/services/ms-engagement/**`
- `/docs/contracts/openapi/engagement.yaml`
- `/docs/contracts/asyncapi/engagement-events.yaml`

## Criterios de aceptación

### Fase F4
- [ ] **F4.1** (`RF-ENC-01..06`, `RF-ENC-08..13`, `PAR-18`): CSAT 5★ (3 dimensiones), gate de nota final, `"prefiero no responder"` y desacoplamiento por cola/lotes hacia `db_surveys_anon` sin `user_id` ni timestamp exacto verificados en BD.
- [ ] **F4.2** (`RF-ENC-10..11`, `KPI-01..07`, `PAR-18`): Agregación automática de `KPI-01..07`, ocultamiento si curso abierto o respuestas `< 5`, y reporte separado de abstenciones.
- [ ] **F4.3** (`RF-NOT-01..05`, `RF-USR-05i`): Motor plantilla+trigger RabbitMQ, campana SSE en vivo y envío de emails restringido exclusivamente a alta/padrón.

### Fase F5 y F6
- [ ] **F5.4** (`RF-ENC-07`): Validación síncrona en encuestas 1★/5★ exigiendo reescritura sin apelación.
- [ ] **F5.6** (`RF-CHT-01..14`): Chat WebSocket (sin archivos), moderación + apelación docente y purga física de `chat_social` al archivar preservando reportados/media-alta `±1` e intacto `chat_academic`.
- [ ] **F6.2** (`RF-CHT-08`, `RF-CHT-13..14`): Menciones `@agente` persistidas en `chat_academic` (conservación 5 años).
- [ ] **F6.5** (`RF-NFR-01`, `PAR-16`): Anonimización/purga final alineada con `tombstones`.
