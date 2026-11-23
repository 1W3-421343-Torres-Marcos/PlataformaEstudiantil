---
name: ms-iam-config
description: "Especificaciones de identidad, roles, 2FA, break-glass, configuración global PAR-01..18, auditoría y retención; usar al trabajar en ms-iam-config o db_iam."
---

# Módulo: ms-iam-config (Identidad, Roles, Config Global y Retención)

## Especificaciones técnicas

- **Stack**: Java 21 + Spring Boot 3.4 + Maven + Flyway + JUnit 5/Mockito.
- **Almacenamiento propio**: PostgreSQL `db_iam` (exclusiva) + Redis (caché `PAR-01..18`, desafíos 2FA, tokens temporales de activación).
- **Seguridad**: emisión de JWT RS256 y exposición de `/.well-known/jwks.json` interno para el Gateway; TOTP RFC 6238 para 2FA; BCrypt/Argon2id para contraseñas.
- **Mecanismo Break-Glass**: comando CLI server-side aislado (fuera de API HTTP y UI), protegido por secreto de instalación externo en variable de entorno.
- **Eventos RabbitMQ**:
  - Publica: `config.parameter.updated`, `user.registered`, `user.activation.requested`, `user.activated`, `admin.security.alert`, `retention.warning.due`, `retention.anonymization.executed`.
  - Consume: `course.archived` (registra fecha base de retención `PAR-16`).

## Reglas de negocio

### Roles y Gobierno (`RF-ROL-01..06`)
- Tres roles planos: `ADMIN` (sin sub-niveles, acceso total), `PROFESOR` (su info y progreso de alumnos de sus cursos), `ALUMNO` (solo su info y progreso).
- `ADMIN` no puede auto-eliminarse; alta y baja de `ADMIN` solo las ejecuta otro `ADMIN`.
- Bloqueo incondicional a nivel aplicación (y verificación transaccional) de quedar con `0` `ADMIN` activos.
- Baja de un `ADMIN` exige confirmación reforzada triple: contraseña actual + código 2FA TOTP + tipear exacto su nombre de usuario.
- Recuperación `break-glass`: solo CLI server-side con secreto de instalación externo; fuerza cambio de contraseña al siguiente login, genera registro completo en auditoría y dispara alerta automática.

### Autenticación, Alta y Seguridad (`RF-NFR-02`, `RF-USR-01..08`, `RF-NFR-09`)
- Usuario/contraseña + 2FA TOTP obligatorio para los 3 roles; sin login federado. El `ADMIN` inicial debe cambiar contraseña en el primer login.
- Alta en 2 pasos secuenciales obligatorios:
  1. **Elegibilidad**: lista blanca gestionada por `ADMIN` para `PROFESOR`; dominio universitario permitido para `ALUMNO`.
  2. **Verificación de posesión**: link de activación de un solo uso enviado por email.
- Campos mínimos de identidad: `Nombres`, `Apellidos`, `Legajo`, `Email`.
- Aceptación obligatoria de T&C (`RF-NFR-09`) cubriendo 4 puntos: (1) conservación académica sin supresión a pedido, (2) purga de chat social con excepción por reporte, (3) anonimato estructural de encuestas, (4) proveedores LLM en uso.
- Primer login: vinculación de cuenta de trabajo de GitHub (no usada para login), selección de avatar y redirección al Guided Tour.
- Restricciones estrictas de visibilidad entre roles y alumnos (`RF-USR-07`, `RF-USR-08`).

### Configuración Global `PAR-01..18` (`RF-CFG-01..06`, `RF-NFR-07`)
- Catálogo exclusivo de `ADMIN` (no sobreescribible por `PROFESOR`) con vigencia estrictamente hacia adelante y **sin recálculo retroactivo**.
- Toda actualización invalida caché Redis y publica `config.parameter.updated` en RabbitMQ.
- Preferencias de usuario e idioma persistidas en `db_iam` (`RF-CFG-03`, `RF-NFR-07`).

| ID | Parámetro | Default | ID | Parámetro | Default |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `PAR-01` | XP base (Básico/Medio/Avanzado) | `100 / 250 / 500` | `PAR-10` | Muestreo auditoría IA | `10%` |
| `PAR-02` | XP desafíos LLM (B/M/A) | `10 / 20 / 30` | `PAR-11` | Similitud anti-fuga | `70%` |
| `PAR-03` | Monedas obligatorio/opcional | `100 / 50` | `PAR-12` | Vidas inicio / máximo | `3 / 3` |
| `PAR-04` | Variación calidad/tiempo | `±15%` | `PAR-13` | Máx. reintentos desafío | `3` (default `0`) |
| `PAR-05` | Modificador evaluador IA | `±20%` | `PAR-14` | Tolerancia calibración | `±5` prom / `±10` dim |
| `PAR-06` | Precio 1 vida | `300` | `PAR-15` | Periodicidad re-calibración | Mensual y cambio versión |
| `PAR-07` | Precio equipamiento | `500` | `PAR-16` | Conservación académica | `5 años` |
| `PAR-08` | Umbral XP desbloqueo sección | `500` | `PAR-17` | Preaviso vencimiento | `90 días` |
| `PAR-09` | Curva 10 niveles XP | `0/250/600/1.100/1.800/2.800/4.200/6.000/8.500/12.000` | `PAR-18` | Mínimo respuestas encuesta | `5` |

### Auditoría y Retención (`RF-NFR-01`, `RF-NFR-10`, Tabla 10)
- Sin borrado físico de entidades del dominio; toda baja es lógica (`deleted_at`/`active=false`).
- Log inmutable de acciones administrativas sensibles y overrides.
- Conservación de datos académicos por `PAR-16` (5 años) desde el cierre del curso; purga nunca automática: pasa a pendiente de decisión con alerta previa (`PAR-17` 90 días); `ADMIN` decide extender plazo o anonimizar todo el mapa PII (usuarios, transcripciones, chat alumno-profesor, código, scores/apelaciones) con auditoría; ante el silencio se conserva.
- Tabla inmutable de `tombstones` para impedir que restaurar backups reviva chats purgados o datos ya anonimizados.

## Archivos que toca

- `/services/ms-iam-config/**`
- `/docs/contracts/openapi/iam-config.yaml`
- `/docs/contracts/asyncapi/iam-events.yaml`

## Criterios de aceptación

### Fase F1
- [ ] **F1.1** (`RF-ROL-01..06`): Roles planos implementados; test unitario/integración prueba rechazo de auto-eliminación, bloqueo de último `ADMIN`, triple confirmación reforzada y flujo CLI `break-glass` auditado.
- [ ] **F1.2** (`RF-NFR-02`, `RF-USR-01..08`, `RF-NFR-09`): Registro en 2 pasos (elegibilidad + link), TOTP obligatorio, cambio forzado de password del `ADMIN` inicial, T&C 4 puntos, vinculación GitHub y emisión JWT RS256 en verde.
- [ ] **F1.3** (`RF-CFG-01..06`, `PAR-01..18`, `RF-NFR-01`, `RF-NFR-07`, `RF-NFR-10`): Catálogo `PAR-01..18` cacheado en Redis, publicación de `config.parameter.updated`, cero recálculo retroactivo, preferencias de idioma y auditoría de cambios.

### Fase F6
- [ ] **F6.5** (`RF-NFR-01`, `RF-NFR-10`, `PAR-16`, `PAR-17`): Ciclo de retención 5 años con preaviso a 90 días, preservación por silencio, anonimización coordinada del mapa completo de PII y registro en `tombstones` verificado.
