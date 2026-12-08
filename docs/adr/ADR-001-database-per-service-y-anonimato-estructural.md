# ADR-001: Database-per-Service y Anonimato Estructural de Encuestas

- **Estado**: Aceptado
- **Fecha**: 2026-12-08
- **Trazabilidad**: `RF-NFR-01`, `RF-ENC-04`, `RF-ENC-12`, `RF-CHT-08`

## Contexto

La plataforma procesa datos con requisitos opuestos de privacidad y retención: identidad/PII académica (conservación de 5 años, `PAR-16`), transcripciones alumno-IA, chat social entre alumnos (purga física al archivar el curso) y encuestas CSAT que deben ser **100% anónimas por estructura del modelo de datos**, no mediante permisos en capa de aplicación.

## Decisión

1. Desplegar un único contenedor PostgreSQL 16 (`pgvector/pgvector:pg16`) con **6 bases de datos lógicas y roles independientes sin acceso cruzado** (validado en `init-databases.sh` revocando `PUBLIC`):
   - `db_iam` (`iam_user`), `db_academic` (`academic_user`), `db_gamification` (`gamification_user`), `db_ai` con extensión `pgvector` (`ai_user`), `db_engagement` (`engagement_user`) y `db_surveys_anon` (`surveys_anon_user`).
2. Aislar las respuestas CSAT en `db_surveys_anon` sin `user_id`, sin claves foráneas hacia `db_engagement`/`db_iam` y sin timestamp exacto, recibidas de forma diferida y desordenada por cola RabbitMQ. El cumplimiento (`COMPLETED`/`DECLINED`) se registra aparte en `db_engagement`.
3. Desplegar MongoDB 7 con dos bases/usuarios separados: `ai_transcripts` (`ai_mongo_user`) y `engagement_chat` (`engagement_mongo_user`) con colecciones separadas `chat_social` (purgable al archivar) y `chat_academic` (conservable 5 años).

## Consecuencias

- **Positivas**: imposible reconstruir la autoría de una respuesta CSAT mediante joins o consultas privilegiadas en `db_engagement`; límites claros entre dominios; un único motor Postgres mantiene acotado el consumo de RAM local.
- **Negativas / Costos**: las validaciones cruzadas (como `draft → activo` o `activo → archivado`) requieren contratos explícitos vía RabbitMQ o REST sincrónico de solo lectura en lugar de joins SQL.
