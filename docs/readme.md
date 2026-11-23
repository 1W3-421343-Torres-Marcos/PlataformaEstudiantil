# Plataforma Estudiantil Gamificada — CodePath

## Resumen ejecutivo

- **Qué es**: Plataforma web de e-learning gamificada orientada a la enseñanza de programación y desarrollo de software. Cada curso se estructura como un roadmap incremental donde los estudiantes resuelven desafíos teóricos y prácticos en un IDE integrado con ejecución aislada y asistencia pedagógica por IA, acumulando XP, monedas, insignias, vidas y equipamiento dentro de un ranking por curso que incide en la promoción y regularidad académica.
- **Para quién**:
  - `ALUMNO`: cursa roadmaps, resuelve desafíos teóricos/prácticos asistido sin soluciones directas, gestiona vidas y economía del curso, participa en ranking, encuestas anónimas y chat/subastas.
  - `PROFESOR`: gestiona padrón y excepciones, diseña cursos/roadmaps/desafíos, calibra evaluadores IA, audita apelaciones/incidentes, realiza el cierre académico y consulta KPIs agregados.
  - `ADMIN`: gobierna roles, seguridad y parámetros globales (`PAR-01..18`), asigna proveedores/modelos LLM, revisa auditorías y ejecuta el ciclo de retención/anonimización.
- **Propósito**: Cubrir el alcance integral del PRD (MVP + Fase 2 + Fase 3) como proyecto profesional de portfolio y práctica real de arquitectura de sistemas distribuidos, mensajería resiliente, aislamiento de datos e integración multi-LLM.

## Principios rectores inamovibles

Las reglas globales y prohibiciones estrictas viven en [AGENTS.md](../AGENTS.md):
1. La IA guía por razonamiento y nunca entrega soluciones finales ni fragmentos resueltos (`RF-IA-04`, `RF-IA-19`).
2. El anonimato de encuestas es estructural en el modelo y base de datos (`RF-ENC-04`, `RF-ENC-12`).
3. Sin borrado físico de entidades del dominio ni producción académica; única excepción: purga física de `chat_social` al archivar curso (`RF-NFR-01`, `RF-CHT-08`).
4. Sin activación de curso (`draft → activo`) sin padrón cargado ni calibración IA aprobada, sin override posible (`RF-IA-36`, `RF-CUR-08b`).
5. Aislamiento económico total por curso (`RF-REC-01`).

## Mapa de módulos y documentación

| Módulo | Ubicación | Almacenamiento propio | Skill de referencia |
| :--- | :--- | :--- | :--- |
| Infraestructura y Borde | `/gateway`, `/infra`, `/docs/contracts`, `/docs/adr` | Redis (rate-limit), RabbitMQ, Judge0, Mailpit | [platform-infra](../.agent/skills/platform-infra/SKILL.md) |
| Interfaz Web | `/frontend` | Estado SPA / LocalStorage de preferencias | [frontend-shell](../.agent/skills/frontend-shell/SKILL.md) |
| Identidad y Config Global | `/services/ms-iam-config` | PostgreSQL `db_iam` + Redis (`PAR-*`/2FA) | [ms-iam-config](../.agent/skills/ms-iam-config/SKILL.md) |
| Núcleo Académico | `/services/ms-academic` | PostgreSQL `db_academic` + Judge0 | [ms-academic](../.agent/skills/ms-academic/SKILL.md) |
| Economía y Ranking | `/services/ms-gamification` | PostgreSQL `db_gamification` + Redis | [ms-gamification](../.agent/skills/ms-gamification/SKILL.md) |
| Orquestación IA | `/services/ms-ai` | PostgreSQL `db_ai` (`pgvector`) + Mongo `ai_transcripts` + Redis | [ms-ai](../.agent/skills/ms-ai/SKILL.md) |
| Encuestas, Notif. y Chat | `/services/ms-engagement` | PostgreSQL `db_engagement`, `db_surveys_anon` + Mongo `chat_*` | [ms-engagement](../.agent/skills/ms-engagement/SKILL.md) |

- **Tablero de avance**: [plan.md](./plan.md)
- **Sistema de diseño UI**: [design.md](./design.md)
- **Contratos REST y eventos**: `docs/contracts/openapi/` y `docs/contracts/asyncapi/`
- **Decisiones de arquitectura**: `docs/adr/`

## Estructura general de carpetas

```text
Plataforma estudiantil/
├── AGENTS.md                       # Reglas persistentes always_on (<= 6 KB)
├── CHANGELOG.md                    # Historial de releases por fase (desde F0)
├── .gitignore                      # Exclusión estricta de secretos y artefactos
├── .env.example                    # Plantilla de variables de entorno
├── .agent/
│   └── skills/                     # Especificación modular bajo demanda
│       ├── platform-infra/SKILL.md
│       ├── frontend-shell/SKILL.md
│       ├── ms-iam-config/SKILL.md
│       ├── ms-academic/SKILL.md
│       ├── ms-gamification/SKILL.md
│       ├── ms-ai/SKILL.md
│       └── ms-engagement/SKILL.md
├── docs/
│   ├── readme.md                   # Resumen ejecutivo y mapa del repositorio
│   ├── plan.md                     # Tablero de progreso por fases F0..F6
│   ├── design.md                   # Tokens visuales, componentes y marca
│   ├── contracts/
│   │   ├── openapi/                # Contratos HTTP/REST por servicio
│   │   └── asyncapi/               # Contratos de eventos RabbitMQ
│   └── adr/                        # Architecture Decision Records
├── infra/                          # Docker Compose, init DBs, k6 y scripts
├── gateway/                        # Spring Cloud Gateway (borde JWT/CORS/RL)
├── frontend/                       # SPA Angular + Tailwind + Monaco + i18n
└── services/
    ├── ms-iam-config/              # Java 21 / Spring Boot
    ├── ms-academic/                # Java 21 / Spring Boot
    ├── ms-gamification/            # Java 21 / Spring Boot
    ├── ms-ai/                      # Python 3.12 / FastAPI / LiteLLM
    └── ms-engagement/              # Java 21 / Spring Boot
```
