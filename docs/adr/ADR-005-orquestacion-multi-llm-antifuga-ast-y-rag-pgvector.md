# ADR-005: Orquestación Multi-LLM, Anti-Fuga AST (`tree-sitter`) y RAG `pgvector`

- **Estado**: Aceptado
- **Fecha**: 2026-12-23
- **Trazabilidad**: `RF-IA-04..36b`, `RF-CHT-05`, `RF-DES-05`, `PAR-02`, `PAR-11`, `PAR-14`, `PAR-15`

## Contexto

CodePath utiliza IA para cinco funciones distintas (`TUTOR`, `EVALUATOR`, `MODERATOR`, `GENERATOR`, `RAG`) con requisitos de integridad pedagógica y resiliencia opuestos: el Tutor debe ser socrático y nunca filtrar soluciones resueltas; el Evaluador debe usar un modelo único calibrado (`PAR-14`) sin fallback silencioso; y las consultas `@agente` y el generador de ejercicios deben fundamentarse exclusivamente en el material del propio curso.

## Decisión

1. **Orquestación Multi-LLM con `LiteLLM` y hot-swap auditado**: cada función se parametriza en `ai_model_assignments` (`db_ai`) con registro inmutable de cambios en `ai_model_assignment_audit`. `EVALUATOR` rechaza fallbacks por contrato.
2. **Guardrails anti-fuga por AST (`tree-sitter`)**: además de heurísticas textuales y detección de jailbreak, el Tutor compara el AST de los fragmentos de código generados frente a la solución de referencia protegida del profesor (`challenge_ai_references`), bloqueando incluso variables renombradas y regenerando una respuesta socrática segura (`PAR-11`).
3. **RAG pedagógico aislado por `course_id` (`pgvector`)**: `course_rag_documents` y `course_rag_chunks` almacenan embeddings `vector(64)` (con respaldo JSONB para entornos SQLite de prueba). Toda recuperación filtra estrictamente por `course_id` y `active = TRUE`, y aplica guardrails anti-fuga antes de responder menciones `@agente` en `chat_academic` o nutrir el generador de práctica (`PAR-02`).
4. **Calibración en 2 niveles y detección de drift (`PAR-15`)**: ningún curso pasa de `DRAFT` a `ACTIVE` sin calibración aprobada. `DriftService` registra desvíos ante cambios de versión o ejecuciones manuales/periódicas emitiendo `ai.drift.detected`, y `GET /courses/{id}/evaluator-cohorts` expone explícitamente cohortes evaluadas con múltiples versiones de modelo.

## Consecuencias

- Aislamiento total de conocimiento y soluciones entre cursos.
- Tolerancia a fallas sin comprometer la objetividad de las evaluaciones (reintentos diferidos `5s/30s/120s` hacia DLQ).
- Costo adicional de mantener embeddings y Golden Sets por curso, mitigado con modo mock determinista para tests y demo reproducible.
