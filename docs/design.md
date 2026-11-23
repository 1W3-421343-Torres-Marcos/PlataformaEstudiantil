# Sistema de Diseño UI — CodePath

## 1. Identidad y principios

- **Estética IDE-first y aprendizaje enfocado**: modo oscuro por defecto para reducir fatiga visual al programar (preparado con CSS variables para tema claro futuro sin romper tokens).
- **Claridad pedagógica**: jerarquía visual estricta sobre decoración; estados de progreso, vidas y reglas visibles sin ruido.
- **Accesibilidad**: contraste mínimo WCAG AA (4.5:1 en texto normal, 3:1 en bordes/componentes grandes) y navegación por teclado completa.

## 2. Paleta de colores (tokens CSS / Tailwind)

| Categoría | Token CSS | Valor HEX | Uso |
| :--- | :--- | :--- | :--- |
| Superficie base | `--bg-app` | `#0B1020` | Fondo principal de la SPA |
| Superficie panel | `--bg-panel` | `#131A2E` | Cards, sidebar, contenedores |
| Superficie elevada | `--bg-elevated` | `#1B2440` | Modales, popovers, filas activas |
| Borde | `--border-default` | `#273252` | Divisores, inputs, cards |
| Texto primario | `--text-primary` | `#F1F5F9` | Títulos y cuerpo principal |
| Texto secundario | `--text-secondary` | `#94A3B8` | Subtítulos, metadatos, labels |
| Texto deshabilitado | `--text-muted` | `#64748B` | Estados bloqueados o inactivos |
| Marca primario | `--brand-primary` | `#6366F1` | CTA principal, foco activo (hover `#4F46E5`) |
| Marca secundario | `--brand-secondary` | `#06B6D4` | Acentos de aprendizaje / enlaces activos |
| Gamificación XP | `--gamif-xp` | `#8B5CF6` | Barra y badges de experiencia |
| Gamificación Monedas | `--gamif-coins` | `#F59E0B` | Saldo, tienda y subastas |
| Gamificación Vidas | `--gamif-lives` | `#EF4444` | Corazones de vida y alertas de 0 vidas |
| Insignia / Nivel | `--gamif-badge` | `#14B8A6` | Niveles, escudos e insignias |
| Ranking P90 | `--rank-p90` | `#22C55E` | Zona candidato a promoción |
| Ranking neutro | `--rank-neutral` | `#64748B` | Zona media anónima |
| Ranking P10 | `--rank-p10` | `#F43F5E` | Zona riesgo de regularidad |
| Semánticos | `--info` / `--warn` / `--error` | `#38BDF8` / `#F59E0B` / `#EF4444` | Feedback, advertencias y bloqueos |

## 3. Tipografías y escala

- **UI Sans**: `'Inter', system-ui, sans-serif`
- **Código / IDE / Legajos / IDs**: `'JetBrains Mono', ui-monospace, monospace`
- **Pesos permitidos**: `400` (regular), `500` (medium), `600` (semibold), `700` (bold).

| Token | Tamaño / Line-height | Uso |
| :--- | :--- | :--- |
| `text-xs` | `12px / 16px` | Badges, IDs, timestamps, hints |
| `text-sm` | `14px / 20px` | Tablas, formularios, chat, cuerpo secundario |
| `text-base` | `16px / 24px` | Cuerpo principal, consignas |
| `text-lg` | `18px / 28px` | Cabeceras de panel / card |
| `text-xl` | `20px / 28px` | Subtítulos de sección |
| `text-2xl` | `24px / 32px` | Títulos de vista |
| `text-3xl` | `30px / 36px` | Métricas KPI y encabezados de portada |

## 4. Espaciado, radios y breakpoints

- **Grilla base**: múltiplos de `4px`. Padding interno de cards `p-4` (`16px`), separación entre paneles `gap-4` (`16px`) o `gap-6` (`24px`).
- **Radios**: `rounded-lg` (`8px`) en inputs, botones y badges; `rounded-xl` (`12px`) en cards, paneles y modales.
- **Breakpoint crítico (`lg: 1024px`)**:
  - `< 1024px` (móvil/tablet estrecha): `DesktopOnlyGuard` bloquea secciones de escritorio (`RF-NFR-05`, `RF-NFR-06`) y mantiene operables solo ranking/perfil/niveles/insignias, notificaciones, chat y subastas.

## 5. Catálogo de componentes reutilizables

- `AppShell`: sidebar colapsable filtrada por rol + topbar con selector de curso activo, indicadores XP/monedas/vidas y campana SSE con badge.
- `DesktopOnlyBanner`: vista de bloqueo en `< 1024px` con icono de escritorio y texto i18n explícito (`"esta sección requiere una computadora"`).
- `RoadmapCanvas` y `RoadmapNode`: grafo/flujo interactivo (`@foblex/flow`) con estados visuales diferenciados (`locked`, `available`, `in_progress`, `completed`) y distintivo obligatorio/opcional.
- `IdeWorkspace`: layout dividido redimensionable con Monaco Editor + consola de resultados Judge0 + panel lateral Tutor IA (badge de nivel de riesgo y desglose de rúbrica 5 dimensiones).
- `RankingTable`: fila propia completa y fijada, top 3 y bottom 3 identificados, cortes P90 (`--rank-p90`) / P10 (`--rank-p10`) anónimos y clicks en terceros sin exposición de identidad.
- `CsatSurveyModal`: escala 5 estrellas sin NPS, 3 dimensiones, botón explícito `"prefiero no responder"` y alerta inline de reescritura obligatoria moderada en extremos 1★/5★.
- `ChatPanel`: canales grupales y 1:1, texto enriquecido con hilos/citas, sin botón de adjuntos/imágenes, soporte de mención `@agente` y flujo de apelación docente.
- `AuctionCard`: tarjeta responsive (apta móvil) con puja actual, cuenta regresiva y confirmación explícita de bloqueo irreversible de monedas.
- `StatusBadge`: estado de curso (`draft` gris, `activo` verde, `archivado` ámbar solo lectura).

## 6. Marca, iconografía e i18n

- **Recursos de marca**: `/frontend/src/assets/brand/` (`logo-full.svg`, `logo-mark.svg`, variantes claro/oscuro). Área de resguardo mínima igual a la altura del isotipo; prohibido deformar, rotar o recolorar fuera de los tokens definidos.
- **Iconografía**: exclusivamente `lucide-angular` con grosor de trazo uniforme `1.75px`.
- **Internacionalización obligatoria (`RF-NFR-07`, `RF-NFR-07b`)**: cero strings hardcodeados en templates o código TypeScript (incluidos `aria-label`, `alt` y placeholders). Toda cadena vive en `/frontend/src/assets/i18n/es.json` vía `ngx-translate`.
