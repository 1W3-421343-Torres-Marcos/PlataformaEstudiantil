# ADR-004: Ejecución de Judge0 CE 1.13.1 en WSL2 con cgroup v2

- **Estado**: Aceptado
- **Fecha**: 2026-12-09
- **Trazabilidad**: `RF-DES-03`, `RF-NFR-04`

## Contexto

Durante F0.1 se detectó que `judge0/judge0:1.13.1` fallaba al ejecutar código en Windows/WSL2 (`cgroup v2`) con el error `Failed to create control group /sys/fs/cgroup/memory/box-N/: No such file or directory`. La causa raíz observada en `/api/app/jobs/isolate_job.rb` de `judge0/judge0:1.13.1` es que, por defecto (`ENABLE_PER_PROCESS_AND_THREAD_TIME_LIMIT=false` y `ENABLE_PER_PROCESS_AND_THREAD_MEMORY_LIMIT=false`), `isolate` se invoca con `--cg`, `--cg-timing` y `--cg-mem=`, los cuales dependen de jerarquías cgroup v1 inexistentes en WSL2.

## Decisión

1. Mantener la imagen oficial inalterada `judge0/judge0:1.13.1` sin introducir imágenes comunitarias de terceros ni modificar el kernel del host.
2. Habilitar en [judge0.conf](file:///c:/Users/marco/Documents/Estudio/practicas%20programacion/Plataforma%20estudiantil/infra/judge0/judge0.conf):
   - `ENABLE_PER_PROCESS_AND_THREAD_TIME_LIMIT=true`
   - `ENABLE_PER_PROCESS_AND_THREAD_MEMORY_LIMIT=true`
   Con ambas banderas activas, `IsolateJob` omite `--cg`, `--cg-timing` y `--cg-mem=`, aplicando límites por proceso/hilo (`-t`, `-w`, `-m`, `-p`) dentro del sandbox `isolate` aislado en la red interna `codepath-sandbox-net` (`internal: true`, `ENABLE_NETWORK=false`).
3. Reforzar en `Judge0Client` el envío explícito de `enable_per_process_and_thread_time_limit` y `enable_per_process_and_thread_memory_limit` configurables por entorno para garantizar consistencia entre entornos WSL2 y Linux nativos.

## Consecuencias

- **Positivas**: ejecución real `Accepted` verificada con imagen oficial `judge0/judge0:1.13.1`, cero dependencias externas no auditadas y cero cambios en `.wslconfig` del desarrollador.
- **Negativas / Costos**: en cgroup v2 las métricas de memoria reportan `max-rss` en lugar de `cg-mem`, lo cual sigue siendo suficiente para los límites del sandbox educativo (`128 MB`).
