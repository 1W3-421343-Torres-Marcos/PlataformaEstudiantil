---
name: ms-academic
description: "Especificaciones de padrón, admisión, Guided Tour, cursos, roadmaps, desafíos y sandbox Judge0; usar al trabajar en ms-academic o db_academic."
---

# Módulo: ms-academic (Padrón, Cursos, Roadmaps, Desafíos y Sandbox)

## Especificaciones técnicas

- **Stack**: Java 21 + Spring Boot 3.4 + Maven + Flyway + JUnit 5/Mockito.
- **Almacenamiento propio**: PostgreSQL `db_academic` (exclusiva) + lectura caché Redis (`PAR-*`).
- **Sandbox Judge0**: cliente HTTP asíncrono/timeout hacia Judge0 CE en Docker para compilar y ejecutar pruebas unitarias de código de alumnos de forma aislada.
- **Integraciones REST sincrónicas bloqueantes (`RF-CUR-08b`, `RF-IA-36`)**:
  - Antes de `draft → activo`: consulta `ms-ai` verificando calibración aprobada del curso (y padrón cargado localmente).
  - Antes de `activo → archivado`: consulta `ms-ai` (0 scores diferidos pendientes) y `ms-gamification` (estados académicos finales confirmados para todos los inscriptos).
- **Eventos RabbitMQ**:
  - Publica: `course.enrollment.validated`, `course.enrollment.pending`, `course.enrollment.exception_granted`, `course.activated`, `course.archived`, `guided_tour.completed`, `challenge.submitted`, `challenge.completed`, `challenge.failed`, `life_recovery.completed`.
  - Consume: `config.parameter.updated`, `course.grades.confirmed`, `ai.calibration.approved`, `retention.anonymization.executed`.

## Reglas de negocio

### Padrón y Admisión (`RF-USR-05b..05i`)
- CRUD completo de padrón por curso (`Legajo` + `email`) y carga masiva acumulativa (CSV) que reporta filas duplicadas o erróneas sin abortar el lote válido.
- Código de invitación único por curso (sin listado público de cursos), regenerable e inválido al pasar a `archivado`.
- Alumno cuyo legajo no figura en el padrón queda en estado pendiente sin acceso a ninguna función del curso; se rutea al `PROFESOR` dueño del curso, quien lo agrega al padrón o le otorga permiso de excepción auditado (`profesor`, `fecha`, `motivo` obligatorio, visible a `ADMIN`).
- Cada alta/validación/excepción dispara evento para email transaccional de estado/habilitación.

### Guided Tour (`RF-TUR-01..05`)
- Obligatorio antes de operar; incluye tour general y por rol (ejercicio Git precargado para `ALUMNO`, flujo de carga de desafío para `PROFESOR`).
- Al finalizar otorga una recompensa en curso real que dispara el tour especial de canje.
- Admite tours adicionales por curso en formato texto, video o presentación.

### Cursos y Roadmaps (`RF-CUR-01..09`, `PAR-08`)
- Creación desde templates; editor gráfico con asistencia de buenas prácticas; editables aun estando publicados.
- Desbloqueo de secciones: en MVP por umbral de XP (`PAR-08` 500 ajustable); en Fase 2 agrega desbloqueo por insignia, desafío específico o fecha. En Fase 3: roadmaps compartidos entre profesores sujetos a moderación.
- Ciclo de vida: `draft → activo → archivado` (`archivado` es estrictamente solo lectura; sin borrado físico).
- Validaciones bloqueantes sin override ni de `ADMIN` (`RF-IA-36`, `RF-CUR-08b`):
  - `draft → activo` exige calibración aprobada en `ms-ai` + padrón cargado.
  - `activo → archivado` exige 0 scores diferidos pendientes en `ms-ai` + estados académicos finales confirmados en `ms-gamification`.

### Desafíos, Entregas, Pool de Vidas y Modo Examen (`RF-DES-01..08`, `RF-REC-04/06`, `RF-EXA-01`, `PAR-02`, `PAR-13`)
- Creados por `ADMIN` o `PROFESOR` y reutilizables entre cursos.
- Atributos obligatorios: dificultad (`BASICO`, `MEDIO`, `AVANZADO`), obligatoriedad booleana manual y reintentos permitidos configurables (`0` a `PAR-13=3`, default `0`) antes de descontar 1 vida.
- Tipos soportados:
  - **Teóricos**: respuesta abierta, opción múltiple, V/F, emparejar, ordenar, conversación y debates.
  - **Prácticos (IDE + Judge0)**: algoritmos, refactorización, hackathons, modelado de arquitectura/microservicios, completado de bloques, encuentra el bug y simulación de code review.
- **Pool de recuperación de vida (`RF-REC-06`)**: exclusivo para alumnos con `0` vidas y obligatorio para continuar; selección aleatoria priorizando ejercicios no resueltos; reintentos ilimitados; otorga exactamente `1` vida al aprobar.
- **Fase 3**: desafíos personalizados generados por LLM (sin límite de reintentos ni consumo de vidas, solo XP `PAR-02`, sin monedas) y Modo Examen sincrónico con validación estricta de ventana horaria.

## Archivos que toca

- `/services/ms-academic/**`
- `/docs/contracts/openapi/academic.yaml`
- `/docs/contracts/asyncapi/academic-events.yaml`

## Criterios de aceptación

### Fase F1
- [x] **F1.4** (`RF-USR-05b..05i`): CRUD y CSV acumulativo con reporte de errores parciales; código de invitación único/regenerable; alumno fuera de padrón bloqueado y excepción con motivo visible a `ADMIN`.
- [x] **F1.5** (`RF-CUR-01..09`, `PAR-08`): Templates, roadmaps lineales con desbloqueo por umbral XP y validaciones bloqueantes `draft→activo` / `activo→archivado` operativas.
- [x] **F1.6** (`RF-DES-01..08`, `RF-REC-04`, `PAR-13`): Desafíos teóricos y prácticos ejecutando pruebas en Judge0 con publicación de `challenge.submitted/completed/failed`.

### Fase F2
- [x] **F2.2** (`RF-REC-04`, `RF-REC-06`): Bloqueo al llegar a 0 vidas y habilitación exclusiva de pool aleatorio priorizando no resueltos para recuperar 1 vida.
- [x] **F2.4** (`RF-CUR-08b`, `RF-RNK-10`, `RF-RNK-12..13`): Verificación bloqueante contra `ms-gamification` antes de archivar curso.

### Fase F3
- [ ] **F3.4** (`RF-IA-36`, `RF-CUR-08b`): Rechazo absoluto de `draft → activo` sin calibración aprobada en `ms-ai` (incluyendo intentos `ADMIN`).
- [ ] **F3.5** (`RF-IA-34`, `RF-NFR-04`): Rechazo de `activo → archivado` si existen scores diferidos pendientes en `ms-ai`.

### Fase F5 y F6
- [ ] **F5.1** (`RF-TUR-01..05`): Guided Tour obligatorio general/por rol + recompensa real y tours de curso.
- [ ] **F5.2** (`RF-CUR-04..07`): Editor gráfico con asistentes y reglas por insignia/desafío/fecha.
- [ ] **F6.3** (`RF-DES-05`, `PAR-02`): Desafíos LLM sin vidas ni monedas operando en sandbox.
- [ ] **F6.4** (`RF-CUR-03`, `RF-EXA-01`): Roadmaps compartidos moderados y Modo Examen validando ventana horaria.
