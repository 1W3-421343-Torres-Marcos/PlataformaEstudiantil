# ADR-007: Retención 5 Años (`PAR-16`/`PAR-17`), Anonimización PII y `tombstones`

- **Estado**: Aceptado
- **Fecha**: 2026-12-23
- **Trazabilidad**: `RF-NFR-01`, `RF-NFR-10`, `RF-CHT-08`, `RF-ENC-04`, `PAR-16`, `PAR-17`

## Contexto

CodePath prohíbe el borrado físico (`hard delete`) de entidades de dominio y producción académica (siendo `chat_social` al archivar el curso la única excepción explícita). Al mismo tiempo, la normativa de retención exige revisar los datos personales tras 5 años (`PAR-16`), sin borrar automáticamente ante la falta de acción de un administrador, e impedir que una restauración de backup resucite identidades anonimizadas.

## Decisión

1. **Orquestación central en `ms-iam-config`**: `course_retention_records` registra la expiración de cada curso archivado (`archived_at + PAR-16`). Al entrar en la ventana de preaviso (`PAR-17`, 90 días por defecto), el curso pasa a `PENDING_DECISION` y se emite `retention.warning.due`. **El silencio preserva los datos**: nunca existe anonimización automática sin acción humana explícita.
2. **Decisión explícita de `ADMIN` (`EXTEND` / `ANONYMIZE`)**: `EXTEND` pospone la fecha de revisión. `ANONYMIZE` inserta un registro inmutable en `retention_tombstones` (que bloquea re-registros o restores con `409 RETENTION_TOMBSTONE_ACTIVE`) y publica `retention.anonymization.executed`.
3. **Propagación distribuida e idempotente por `event_id`**:
   - `ms-academic`: anonimiza `legajo`/`email` en padrón e inscripciones, reemplaza `source_code` por `[ANONYMIZED]` y registra `academic_retention_tombstones`.
   - `ms-gamification`: anonimiza PII en `course_student_wallets` (`anonymizePii`) preservando intacto el `wallet_ledger`.
   - `ms-ai`: anonimiza `student_user_id` en `ai_transcripts` (MongoDB) y registra `ai_retention_tombstones`.
   - `ms-engagement`: anonimiza `content` y `senderUserId` en `chat_academic` y registra `chat_purge_tombstones`, **sin tocar jamás `db_surveys_anon`** (ya estructuralmente anónima).

## Consecuencias

- Se cumple el equilibrio entre trazabilidad académica de largo plazo y minimización de PII.
- Los `tombstones` por servicio garantizan anti-resurrección tras backups/restores parciales o eventos duplicados.
- El anonimato estructural de encuestas y la inmutabilidad del Ledger permanecen intactos.
