param(
    [string]$EnvFile = ".env",
    [string]$GatewayUrl = ""
)

$ErrorActionPreference = "Stop"

$llmMock = $env:LLM_MOCK_MODE
if ([string]::IsNullOrWhiteSpace($llmMock) -and (Test-Path $EnvFile)) {
    foreach ($line in Get-Content $EnvFile) {
        $trimmed = $line.Trim()
        if ($trimmed -match "^LLM_MOCK_MODE\s*=\s*(.+)$") {
            $llmMock = $matches[1].Trim()
        }
    }
}

if ($llmMock -ne "true") {
    Write-Error "ABORTADO: LLM_MOCK_MODE debe ser 'true' para ejecutar la prueba de carga k6 F4.5 (valor actual: '$llmMock')."
    exit 1
}

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$k6Dir = Join-Path $repoRoot "infra\k6"
$summaryPath = Join-Path $k6Dir "summary-f4.json"

$k6Cmd = Get-Command k6 -ErrorAction SilentlyContinue
if ($null -ne $k6Cmd) {
    $targetUrl = if ([string]::IsNullOrWhiteSpace($GatewayUrl)) { "http://localhost:8080" } else { $GatewayUrl }
    Write-Host "Ejecutando k6 local contra $targetUrl (LLM_MOCK_MODE=true)..." -ForegroundColor Cyan
    & k6 run -e "K6_GATEWAY_URL=$targetUrl" --summary-export $summaryPath (Join-Path $k6Dir "mvp-120-sessions.js")
    exit $LASTEXITCODE
}

$dockerTargetUrl = if ([string]::IsNullOrWhiteSpace($GatewayUrl)) { "http://host.docker.internal:8080" } else { $GatewayUrl }
Write-Host "k6 no detectado en PATH; ejecutando via Docker grafana/k6 contra $dockerTargetUrl (LLM_MOCK_MODE=true)..." -ForegroundColor Cyan
docker run --rm --add-host=host.docker.internal:host-gateway -v "${k6Dir}:/scripts" -e "K6_GATEWAY_URL=$dockerTargetUrl" grafana/k6:latest run --summary-export /scripts/summary-f4.json /scripts/mvp-120-sessions.js
exit $LASTEXITCODE
