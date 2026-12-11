---
name: frontend-shell
description: "Especificaciones de la SPA Angular, Monaco Editor, editor de roadmaps, i18n, DesktopOnlyGuard, SSE y WebSockets; usar al desarrollar interfaces, rutas o guards del frontend."
---

# Módulo: frontend-shell (SPA Angular)

## Especificaciones técnicas

- **Stack**: Angular 19 (componentes standalone, signals, control flow nativo) + TypeScript estricto + Tailwind CSS 3.4 + `lucide-angular` + `ngx-translate`.
- **Componentes especializados**:
  - **Monaco Editor**: IDE embebido para desafíos prácticos, resaltado de sintaxis, ejecución contra Judge0 y panel lateral de Tutor IA.
  - **`@foblex/flow`**: editor gráfico interactivo de roadmaps de aprendizaje con validación de buenas prácticas.
- **Tiempo real**:
  - **SSE (`EventSource`)**: suscripción a campana de notificaciones in-app con actualización de badge en vivo.
  - **WebSockets**: chat interno grupal/1:1 (F2/F3) y subastas en tiempo real (F3).
- **Guards e Interceptors**:
  - `AuthGuard` y `RoleGuard` (`ADMIN`, `PROFESOR`, `ALUMNO`), flujo obligatorio de 2FA TOTP y aceptación de T&C.
  - `GuidedTourGuard`: impide operar en funciones principales hasta completar tour general y por rol.
  - `SurveyGateGuard`: bloquea visualización de calificación/estado final hasta completar o declinar encuesta CSAT.
  - `DesktopOnlyGuard`: evalúa breakpoint `< 1024px` y renderiza `DesktopOnlyBanner`.
  - Interceptor HTTP: adjunta JWT Bearer, propaga `X-Correlation-Id` y traduce errores API mediante claves i18n.
- **Sistema visual**: cumplimiento estricto de tokens, tipografías (`Inter`, `JetBrains Mono`), componentes y logo en `docs/design.md`.

## Reglas de negocio

- **Web de escritorio y restricciones móviles (`RF-NFR-05`, `RF-NFR-06`)**:
  - En móvil (`< 1024px`) SOLO se habilitan: consulta de ranking/perfil/niveles/insignias, notificaciones, chat interno y subastas.
  - `DesktopOnlyGuard` bloquea mostrando explícitamente `"esta sección requiere una computadora"` (clave i18n) en: IDE, desafíos, encuestas, compra directa, editor de roadmaps, padrón y cierre de curso.
- **Internacionalización desde día 1 (`RF-NFR-07`, `RF-NFR-07b`)**:
  - Cero strings visibles hardcodeados en HTML o TS (incluidos `placeholder`, `title`, `alt`, `aria-label` y mensajes de error).
  - MVP publicado únicamente en español (`/frontend/src/assets/i18n/es.json`), respetando preferencia de idioma del usuario.
- **Curso archivado (`RF-CUR-08`, `RF-CUR-09`)**: al entrar a un curso en estado `archivado`, toda la UI se presenta en modo estrictamente solo lectura.
- **Encuestas y moderación (`RF-ENC-06`, `RF-ENC-07`)**: en comentarios extremos (1★/5★) rechazados por Moderador IA, mostrar solicitud de reescritura en pantalla sin botón de apelación para preservar el anonimato.
- **Ranking en UI (`RF-RNK-06..09`)**: clicks sobre filas de otros alumnos no muestran identidad ni perfil oculto (solo top 3 / bottom 3 identificados y cortes P90/P10 anónimos).

## Archivos que toca

- `/frontend/**`
- `/frontend/src/assets/i18n/es.json`
- `/frontend/src/assets/brand/**`
- `/docs/design.md`

## Criterios de aceptación

### Fase F0
- [x] **F0.4** (`RF-NFR-05`, `RF-NFR-06`, `RF-NFR-07`, `RF-NFR-07b`): Shell Angular compila, 0 textos hardcodeados en templates/TS, tokens de `docs/design.md` aplicados y `DesktopOnlyGuard` renderiza el aviso explícito en viewport `< 1024px`.

### Fase F1
- [x] **F1.7** (`RF-NFR-05..07`, `RF-DES-01..08`): Vistas operables de Auth + 2FA TOTP + T&C, panel `PAR-01..18`, padrón de curso, roadmap lineal y workspace Monaco conectado a Judge0.

### Fase F2
- [x] **F2.5** (`RF-NFR-05..06`, `RF-RNK-01..13`): Vistas de billetera por curso, pool de recuperación ante 0 vidas, ranking (operable en móvil sin filtrar identidades) y cierre docente (bloqueado en móvil).

### Fase F3
- [x] **F3.6** (`RF-IA-01..36b`): UI integrada de Tutor IA en IDE, desglose de rúbrica 5 dimensiones + confianza, apelaciones y consola `ADMIN`/docente de modelos y calibración Golden Set.

### Fase F4
- [ ] **F4.4** (`RF-NFR-05..07b`, `RF-ENC-01..13`, `RF-NOT-01..05`): Modal CSAT bloqueando nota final hasta responder/declinar, dashboard KPIs docente/admin y campana SSE operativa en móvil y escritorio.

### Fase F5
- [ ] **F5.1**..**F5.6** (`RF-TUR-01..05`, `RF-CUR-04..07`, `RF-INT-01..03`, `RF-ENC-07`, `RF-IA-16..18`, `RF-CHT-01..14`): Guided Tour interactivo + canje, editor gráfico `@foblex/flow`, tienda directa/equipamiento, reescritura moderada en encuestas, bandeja auditoría 10% y chat WebSocket (sin adjuntos, operable en móvil).

### Fase F6
- [ ] **F6.1**..**F6.4** (`RF-INT-04..06`, `RF-CHT-05`, `RF-DES-05`, `RF-CUR-03`, `RF-EXA-01`): Vista móvil de subastas, menciones `@agente` en chat, desafíos LLM personalizados, catálogo de roadmaps compartidos y Modo Examen con temporizador.
