---
name: ms-ai
description: "Especificaciones del microservicio Python de IA multi-LLM, tutor anti-fuga, evaluador calibrado, moderador, RAG y generador; usar al trabajar en ms-ai, db_ai o ai_transcripts."
---

# Módulo: ms-ai (Orquestación Multi-LLM, Tutor, Evaluador, Moderador y RAG)

## Especificaciones técnicas

- **Stack**: Python 3.12 + FastAPI + Pydantic v2 (`async/await`) + LiteLLM (capa agnóstica multi-proveedor) + `tree-sitter` (comparación AST anti-fuga) + Alembic + `pytest`.
- **Almacenamiento propio**:
  - PostgreSQL `db_ai` con extensión `pgvector` (configuración global de modelos por función, rúbricas versionadas, Golden Sets, calibraciones, incidentes, apelaciones y embeddings RAG).
  - MongoDB `ai_transcripts` (colección exclusiva para transcripciones alumno-IA + metadata completa).
  - Redis (rate-limiting por usuario, caché de parámetros `PAR-*`).
- **Endpoints REST internos**:
  - Validación sincrónica `ms-academic`: `GET /internal/courses/{id}/calibration-status` (bloqueante `draft → activo`) y `GET /internal/courses/{id}/pending-evaluations` (bloqueante `activo → archivado`).
  - Moderador sincrónico: `POST /internal/moderate` (usado por `ms-engagement` en encuestas 1★/5★ y chat).
- **Eventos RabbitMQ**:
  - Consume: `challenge.submitted`, `ai.evaluation.retry`, `config.parameter.updated`, `retention.anonymization.executed`.
  - Publica: `ai.evaluation.completed`, `ai.appeal.overridden`, `ai.jailbreak.detected`, `ai.calibration.approved`, `ai.drift.detected`.

## Reglas de negocio

### Arquitectura Multi-LLM (`RF-IA-11`, `RF-IA-22..26`, `RF-IA-35`)
- Asignación global por función configurada por `ADMIN` y auditada: `(a) tutor`, `(b) evaluador`, `(c) moderador`, `(d) generador`, `(e) rag`.
- `tutor`, `moderador`, `generador` y `rag` admiten pools multi-modelo con fallback; el `evaluador` usa **estrictamente un único modelo activo a la vez**.
- Límites de consumo por usuario controlados en Redis.

### Tutor Pedagógico y Salvaguardas (`RF-IA-01..10`, `RF-IA-19..21`, `PAR-11`)
- **Regla suprema (`RF-IA-04`, `RF-IA-19`)**: el Tutor jamás entrega la solución final ni fragmentos resueltos; solo guía por razonamiento socrático/pistas graduales.
- Toda interacción + metadata (curso, desafío, nivel de riesgo, timestamps, modelo) se persiste en MongoDB `ai_transcripts`.
- **Niveles de riesgo diferenciados**: `alto` (completado de bloques, encuentra el bug), `medio` (algoritmos, refactorización, modelado), `bajo` (hackathon, simulación de code review).
- Filtro de intención y perímetro temático del curso.
- **Anti-jailbreak**: ante intento de evasión de instrucciones, responde bloqueo silencioso (mensaje neutro genérico sin revelar detección) y registra incidente visible al `PROFESOR`.
- **Filtro anti-fuga (`RF-IA-20`, `PAR-11`)**: antes de responder al alumno, compara la respuesta generada contra la solución esperada usando `tree-sitter` (AST) + similitud de texto normalizado; si supera `PAR-11` (`70%`), bloquea la salida y regenera con prompt restrictivo.

### Evaluador Separado, Calibración y Drift (`RF-IA-12..18`, `RF-IA-25`, `RF-IA-28..36b`, `PAR-10`, `PAR-14`, `PAR-15`)
- Invocación estrictamente separada del Tutor; persiste `model_id`, `model_version` y `rubric_version` en cada score.
- **Rúbrica declarativa portable versionada** (pesos fijos): `Autonomía 30%`, `Claridad 25%`, `Progresión 20%`, `Límites 15%`, `Eficiencia 10%`.
- Anti prompt-injection: la transcripción del alumno se encapsula y procesa estrictamente como datos, nunca como instrucciones.
- Transparencia por dimensión + nivel de confianza devueltos al alumno.
- **Muestreo auditoría humana (`PAR-10`)**: selecciona `10%` de evaluaciones priorizando alumnos cercanos a los bordes `P90`.
- **Apelaciones (`RF-IA-18`)**: alumno apela score → `PROFESOR` puede ejecutar override auditado con motivo → emite `ai.appeal.overridden` para ajustar XP en `ms-gamification`.
- **Golden Set en 2 niveles**:
  1. **Base de plataforma**: habilita un modelo solo si su desvío cae dentro de `PAR-14` (`±5` promedio / `±10` por dimensión).
  2. **Calibración por curso**: obligatoria y bloqueante (sin override ni de `ADMIN`) antes de activar curso (`RF-IA-36`); emite alerta cuando un curso en `draft` se acerca a su fecha de inicio sin calibrar (`RF-IA-36b`).
- **Drift (`PAR-15`, `RF-IA-32`, `RF-IA-33`)**: re-calibración mensual y ante cambio de versión; señaliza cohortes evaluadas bajo más de un modelo si hubo cambio en caliente.

### Resiliencia (`RF-IA-27`, `RF-IA-34`, `RF-NFR-04`)
- **Caída del Tutor**: el alumno puede entregar igualmente el desafío recibiendo score IA neutro (sin `PAR-05`).
- **Caída del Evaluador**: la entrega se acepta al instante con XP base y monedas; la evaluación queda pendiente en cola de reintentos/DLQ de RabbitMQ y **bloquea el archivo del curso** hasta resolverse.

### Moderador, RAG y Generador (`RF-CHT-09..12`, `RF-ENC-07`, `RF-IA-08`, `RF-DES-05`, `PAR-02`)
- **Moderador**: clasifica severidad (`baja`, `media`, `alta`) y categorías (`convivencia`, `integridad`, `base64`), devolviendo veredicto limpio sin exponer reglas o heurísticas internas.
- **Fase 3**: RAG sobre material del curso indexado en `pgvector` (`RF-IA-08`), respuestas `@agente` en chat grupal sin entregar soluciones y generación de desafíos personalizados (`RF-DES-05`, `PAR-02`).

## Archivos que toca

- `/services/ms-ai/**`
- `/docs/contracts/openapi/ai.yaml`
- `/docs/contracts/asyncapi/ai-events.yaml`

## Criterios de aceptación

### Fase F3
- [ ] **F3.1** (`RF-IA-01..03`, `RF-IA-11`, `RF-IA-22..26`, `RF-IA-35`): Capa LiteLLM multi-proveedor configurable por `ADMIN` con auditoría, rate-limit Redis y transcripciones persistidas en `ai_transcripts`.
- [ ] **F3.2** (`RF-IA-04..10`, `RF-IA-19..21`, `PAR-11`): `pytest` verifica niveles de riesgo, perímetro temático, bloqueo silencioso anti-jailbreak con alerta docente y bloqueo/regeneración ante similitud AST/texto > 70%.
- [ ] **F3.3** (`RF-IA-12..18`, `RF-IA-25`, `PAR-05`): Evaluador independiente con modelo único, rúbrica versionada 30/25/20/15/10, anti prompt-injection y emisión de ajuste `PAR-05`.
- [ ] **F3.4** (`RF-IA-28..33`, `RF-IA-36`, `RF-IA-36b`, `PAR-14`): Golden Set plataforma (`±5`/`±10`) y calibración por curso bloqueando activación en `ms-academic`, más alerta previa al inicio.
- [ ] **F3.5** (`RF-IA-18`, `RF-IA-27`, `RF-IA-34`, `RF-NFR-04`): Resiliencia ante caída Tutor/Evaluador con DLQ RabbitMQ bloqueando archivo y flujo completo de apelación + override auditado.

### Fase F5 y F6
- [ ] **F5.4** (`RF-ENC-07`, `RF-CHT-09..12`): Endpoint Moderador detectando severidad y categorías (incluido `base64`) sin filtrar detalles internos.
- [ ] **F5.5** (`RF-IA-16..18`, `PAR-10`): Muestreo automático del 10% priorizando bordes P90.
- [ ] **F6.2** (`RF-IA-08`, `RF-CHT-05`): Pipeline RAG con `pgvector` y respuestas `@agente` fundamentadas.
- [ ] **F6.3** (`RF-DES-05`, `PAR-02`): Generador de desafíos personalizados respetando `PAR-02`.
- [ ] **F6.5** (`RF-IA-32`, `RF-IA-33`, `PAR-15`): Detección periódica de drift y señalización de cohortes multi-modelo.
