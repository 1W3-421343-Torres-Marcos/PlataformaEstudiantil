# ADR-003: Mensajería RabbitMQ, Idempotencia por `event_id` y Dead Letter Queues

- **Estado**: Aceptado
- **Fecha**: 2026-12-08
- **Trazabilidad**: `RF-NFR-04`, `RF-IA-27`, `RF-IA-34`, `RF-CUR-08b`

## Contexto

Los flujos de economía (`ms-gamification`), evaluación IA (`ms-ai`), notificaciones y encuestas anónimas (`ms-engagement`) deben tolerar picos de carga (120 sesiones concurrentes) y caídas temporales de proveedores LLM sin bloquear las entregas de alumnos ni duplicar acreditaciones de XP o monedas.

## Decisión

1. Usar **RabbitMQ 3.13** como bus asíncrono por defecto con tres Topic Exchanges durables:
   - `codepath.events`: exchange principal de publicación.
   - `codepath.retry`: colas `*.retry` con TTL backoff escalonado (5s, 30s, 120s) que reencolan hacia `codepath.events`.
   - `codepath.dlx`: Dead Letter Exchange que deriva mensajes fallidos tras agotar reintentos a `*.dlq` para inspección o reproceso.
2. Exigir en todo evento el `EventEnvelope` definido en `/docs/contracts/asyncapi/platform-events.yaml` con `event_id` (UUID v4) obligatorio; todo consumidor debe registrar `event_id` procesado en su propia BD para garantizar idempotencia ante reentregas.
3. Restringir llamadas **REST sincrónicas inter-servicio** exclusivamente a validaciones bloqueantes de estado o moderación en tiempo real (`draft → activo` verificando calibración aprobada, `activo → archivado` verificando 0 evaluaciones diferidas y estados finales confirmados, y Moderador IA síncrono).

## Consecuencias

- **Positivas**: una caída de LLM no impide entregas ni acredita XP/monedas duplicados; las encuestas pueden encolarse en lotes desordenados preservando anonimato; las fallas persistentes quedan aisladas en DLQ sin detener colas vivas.
- **Negativas / Costos**: requiere consistencia eventual en UI (por ejemplo, evaluaciones IA diferidas que ajustan XP al procesarse) y monitoreo explícito de `*.dlq` antes de permitir el archivo de cursos.
