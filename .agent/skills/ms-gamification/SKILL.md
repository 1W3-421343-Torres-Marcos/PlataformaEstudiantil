---
name: ms-gamification
description: "Especificaciones de economía Ledger por curso, vidas, insignias, equipamiento, intercambio, subastas, niveles, ranking y cierre académico; usar al trabajar en ms-gamification o db_gamification."
---

# Módulo: ms-gamification (Economía Ledger, Vidas, Subastas, Ranking y Cierre)

## Especificaciones técnicas

- **Stack**: Java 21 + Spring Boot 3.4 + Maven + Flyway + JUnit 5/Mockito.
- **Almacenamiento propio**: PostgreSQL `db_gamification` (exclusiva; transacciones `SERIALIZABLE`/locks pesimistas para Ledger y pujas) + Redis (caché `PAR-*`, aceleración opcional de leaderboard).
- **WebSockets / Subastas (F3)**: emisión de estado en tiempo real de pujas por curso vía STOMP/WS.
- **Eventos RabbitMQ**:
  - Consume (idempotente por `event_id` único en tabla `processed_events`): `challenge.completed`, `challenge.failed`, `life_recovery.completed`, `guided_tour.completed`, `ai.evaluation.completed`, `ai.appeal.overridden`, `config.parameter.updated`, `retention.anonymization.executed`.
  - Publica: `ranking.zone.changed`, `course.grades.confirmed`, `badge.awarded`, `auction.closed`, `auction.cancelled`.
- **Endpoint REST interno**: verificación sincrónica llamada por `ms-academic` antes de archivar curso (todos los alumnos con estado académico final confirmado).

## Reglas de negocio

### Economía Ledger por Curso (`RF-REC-01..05`, `PAR-01..05`, `PAR-12`)
- **Aislamiento estricto por curso (`RF-REC-01`)**: toda billetera, saldo, insignia, vida y equipamiento pertenece a un único `(user_id, course_id)`. Prohibido transferir o gastar recursos entre cursos.
- Ledger inmutable: `saldo_disponible`, `saldo_bloqueado` y tabla append-only `wallet_ledger` con restricción única sobre `event_id` (sin updates ni deletes físicos).
- **Cálculo de XP**: `XP base (PAR-01: 100/250/500)` + `variación calidad/tiempo (PAR-04: ±15%)` + `modificador evaluador IA (PAR-05: ±20%)`. Si llega evaluación diferida o override de apelación, se inserta movimiento de ajuste (nunca se muta el movimiento original). Desafíos LLM de Fase 3 otorgan solo XP `PAR-02` (`10/20/30`).
- **Monedas**: `PAR-03` (`100` desafío obligatorio / `50` opcional); nunca se otorgan monedas en desafíos generados por LLM (`PAR-02`).
- **Vidas**: saldo inicial y tope `PAR-12` (`3/3`), más contador histórico independiente `vidas_perdidas_historicas` por curso (`RF-RNK-05`, `RF-RNK-12`) que nunca decrece al recuperar vida en el pool o comprar vidas.
- **Insignias y Equipamiento**: insignias son cosméticas, intransferibles y destacables en perfil sin efecto mecánico; equipamiento es consumible de un solo uso con efecto mecánico (ej. escudo evita perder vida al agotar reintentos).

### Intercambio y Subastas (`RF-INT-01..06`, `PAR-06`, `PAR-07`)
- Monedas canjeables únicamente por vidas (`PAR-06: 300`) o equipamiento (`PAR-07: 500`) del mismo curso.
- Fase 2: compra directa validando tope de vidas (`PAR-12`) y débito atómico.
- Fase 3: subastas creadas por `PROFESOR` (duración y puja mínima opcional). Al pujar: bloqueo atómico en `saldo_bloqueado`, prohibido retirar o bajar puja; al superar puja o cerrar subasta, el ganador debita definitivamente y el resto libera su `saldo_bloqueado`; cancelación docente libera el 100% bloqueado.

### Niveles, Ranking y Cierre Académico (`RF-NIV-01..05`, `RF-RNK-01..13`, `PAR-09`)
- Hasta 10 niveles cosméticos por curso (curva `PAR-09` o personalizada por profesor); la XP acumulada nunca se resetea al cambiar de nivel.
- **Ranking por curso**:
  - Muestra fila propia completa, `top 3` y `bottom 3` identificados, y cortes `P90`/`P10` anónimos; clicks en filas ajenas no exponen identidad.
  - Percentiles `P90`/`P10` se activan únicamente cuando el curso tiene `≥ 10` alumnos.
  - **Candidato a promoción (`P90` verde)**: ubicado en P90 + `0` `vidas_perdidas_historicas` + `100%` de desafíos obligatorios aprobados. **Candidato a perder regularidad (`P10` rojo)**.
  - **Desempate en cascada**: 1° más insignias → 2° menos `vidas_perdidas_historicas` → 3° más ejercicios completados.
- **Cierre académico manual obligatorio (`RF-RNK-10`, `RF-RNK-12`, `RF-RNK-13`)**: el profesor asigna estado final (`promocionado`, `regular`, `no_regular`, `abandono`) con resumen exportable (CSV/JSON) y emite `course.grades.confirmed`.

## Archivos que toca

- `/services/ms-gamification/**`
- `/docs/contracts/openapi/gamification.yaml`
- `/docs/contracts/asyncapi/gamification-events.yaml`

## Criterios de aceptación

### Fase F2
- [x] **F2.1** (`RF-REC-01..03`, `PAR-01`, `PAR-03`, `PAR-04`): Ledger inmutable aislado por `course_id`, consumo idempotente por `event_id` verificado ante mensajes repetidos y cálculo correcto XP/monedas.
- [x] **F2.2** (`RF-REC-04`, `RF-REC-06`, `RF-RNK-05`, `RF-RNK-12`, `PAR-12`): Descuento de vida al agotar reintentos, preservación de `vidas_perdidas_historicas` y acreditación de exactamente 1 vida tras pool de recuperación.
- [x] **F2.3** (`RF-NIV-01..05`, `RF-RNK-01..11`, `PAR-09`): Niveles cosméticos sin reset XP, enmascaramiento fuera de top/bottom 3, regla ≥10 alumnos para P90/P10 y desempate en 3 niveles probado.
- [x] **F2.4** (`RF-RNK-10`, `RF-RNK-12..13`, `RF-CUR-08b`): Cierre manual exportable con 4 estados finales, evento `course.grades.confirmed` y respuesta síncrona a `ms-academic`.

### Fase F3, F5 y F6
- [ ] **F3.3** & **F3.5** (`PAR-05`, `RF-IA-18`, `RF-IA-34`): Aplicación de modificador `PAR-05` diferido y recálculo vía ajuste ante override de apelación.
- [ ] **F5.3** (`RF-REC-05`, `RF-INT-01..03`, `PAR-06`, `PAR-07`): Insignias destacables, compra directa de vidas/equipamiento y uso efectivo de escudo.
- [ ] **F6.1** (`RF-INT-04..06`): Subastas concurrentes con bloqueo atómico sin saldos negativos, liberación a perdedores/cancelación y notificación WS.
