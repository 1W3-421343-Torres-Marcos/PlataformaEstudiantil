# ADR-006: Tiempo Real (SSE / WebSockets), Tickets Efímeros Redis y Subastas Atómicas

- **Estado**: Aceptado
- **Fecha**: 2026-12-23
- **Trazabilidad**: `RF-INT-04..06`, `RF-CHT-01..14`, `RF-NOT-01..05`, `RF-NFR-05..06`

## Contexto

Los navegadores no permiten enviar el encabezado `Authorization: Bearer <jwt>` al abrir conexiones nativas `EventSource` (SSE) o `WebSocket`. Pasar el JWT por query string expone credenciales en logs de proxy e historial. Además, las subastas por curso requieren concurrencia segura sin doble gasto de monedas ni deadlocks.

## Decisión

1. **Tickets efímeros de un solo uso en Redis (`GETDEL`)**: los endpoints autenticados `POST .../sse-ticket`, `POST .../chat/ws-ticket` y `POST .../auctions/ws-ticket` generan tokens opacos con TTL corto (`45s`). El API Gateway valida y consume atómicamente el ticket en Redis (`sse:ticket:` / `ws:ticket:`) antes de enrutar al microservicio e inyectar `X-User-Id`, `X-User-Role` y `X-Gateway-Secret`.
2. **Enrutamiento de subastas y chat vía WebSocket**: `/ws/chat/**` hacia `ms-engagement` y `/ws/auctions/**` hacia `ms-gamification` comparten el mismo borde seguro y reconexión con backoff exponencial en Angular.
3. **Subastas atómicas con locks pesimistas ordenados por UUID**: `AuctionService` adquiere `SELECT ... FOR UPDATE` sobre la subasta y sobre las billeteras involucradas ordenadas por `UUID` ascendente para evitar deadlocks. Al pujar, valida que supere el líder (`409 BID_MUST_EXCEED_CURRENT`), bloquea `blocked_coins` del pujador y libera al 100% las monedas del líder desplazado dentro de la misma transacción. No existe retiro ni bajada de puja.
4. **Cierre y adjudicación determinista**: un `@Scheduled` cierra subastas vencidas, captura `blocked_coins` del ganador, acredita el ítem (`LIFE_SHIELD` / `EXTRA_LIFE` respetando `PAR-12`) y emite `auction.closed` o `auction.cancelled`.

## Consecuencias

- Ningún JWT viaja jamás en query strings de SSE/WS.
- La concurrencia alta en pujas mantiene invariante contable estricta (`coins_balance >= 0`, `blocked_coins >= 0`) dentro del curso.
- Las subastas, billetera, ranking, chat y notificaciones operan también desde dispositivos móviles (sin `desktopOnlyGuard`).
