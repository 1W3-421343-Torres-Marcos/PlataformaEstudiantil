$ErrorActionPreference = "Stop"

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$ComposeFile = Join-Path $RepoRoot "infra\docker-compose.yml"
$EnvFile = Join-Path $RepoRoot ".env"
$GatewayJar = Join-Path $RepoRoot "gateway\target\codepath-gateway-0.1.0-SNAPSHOT.jar"
$FrontendDir = Join-Path $RepoRoot "frontend"
$DevKeysScript = Join-Path $PSScriptRoot "gen-dev-keys.ps1"
$DevPublicKey = Join-Path $RepoRoot "infra\data\dev-keys\jwt-public.pem"

if (-not (Test-Path $EnvFile)) {
    throw "No se encontró $EnvFile. Copiá .env.example a .env antes de ejecutar smoke-f0.ps1."
}

$envMap = @{}
foreach ($line in Get-Content $EnvFile) {
    $trimmed = $line.Trim()
    if (-not $trimmed -or $trimmed.StartsWith("#")) { continue }
    $idx = $trimmed.IndexOf("=")
    if ($idx -gt 0) {
        $k = $trimmed.Substring(0, $idx).Trim()
        $v = $trimmed.Substring($idx + 1).Trim()
        $envMap[$k] = $v
    }
}

$redisPassword = if ($envMap.ContainsKey("REDIS_PASSWORD")) { $envMap["REDIS_PASSWORD"] } else { "" }
$redisPort = if ($envMap.ContainsKey("REDIS_PORT") -and $envMap["REDIS_PORT"]) { $envMap["REDIS_PORT"] } else { "6379" }
$gatewayPort = if ($envMap.ContainsKey("GATEWAY_PORT") -and $envMap["GATEWAY_PORT"]) { $envMap["GATEWAY_PORT"] } else { "8080" }

Write-Host "[1/6] Verificando servicios Docker base (Postgres, Mongo, Redis, RabbitMQ, Mailpit)..."
& docker compose -f $ComposeFile --env-file $EnvFile up -d --wait | Out-Host
if ($LASTEXITCODE -ne 0) { throw "Falló docker compose up -d --wait." }

if (-not (Test-Path $GatewayJar)) {
    Write-Host "[2/6] Empaquetando Gateway JAR..."
    & mvn -f (Join-Path $RepoRoot "gateway\pom.xml") -B -DskipTests package | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "Falló mvn package de /gateway." }
} else {
    Write-Host "[2/6] Gateway JAR encontrado en $GatewayJar."
}

Write-Host "[3/6] Generando token RS256 de prueba con claves locales..."
$jwtToken = (& powershell -NoProfile -ExecutionPolicy Bypass -File $DevKeysScript -EmitToken).Trim()
if ($LASTEXITCODE -ne 0 -or -not $jwtToken) { throw "No se pudo emitir JWT RS256 de prueba." }

$nvmNode22 = "C:\Users\marco\AppData\Local\nvm\v22.23.5"
if (Test-Path $nvmNode22) {
    $env:PATH = "$nvmNode22;$env:PATH"
}

$runId = [guid]::NewGuid().ToString("N").Substring(0, 8)
$tempDir = [IO.Path]::GetTempPath()
$gwOutLog = Join-Path $tempDir "codepath-gw-$runId.out.log"
$gwErrLog = Join-Path $tempDir "codepath-gw-$runId.err.log"
$ngOutLog = Join-Path $tempDir "codepath-ng-$runId.out.log"
$ngErrLog = Join-Path $tempDir "codepath-ng-$runId.err.log"

$gwProc = $null
$ngProc = $null
$failed = $false

function Stop-ProcessTree {
    param([System.Diagnostics.Process]$Process)
    if ($null -ne $Process -and -not $Process.HasExited) {
        & taskkill /PID $Process.Id /T /F 2>$null | Out-Null
    }
}

try {
    Write-Host "[4/6] Levantando API Gateway (perfil dev, puerto $gatewayPort)..."
    $env:SPRING_PROFILES_ACTIVE = "dev"
    $env:REDIS_HOST = "127.0.0.1"
    $env:REDIS_PORT = $redisPort
    $env:REDIS_PASSWORD = $redisPassword
    $env:GATEWAY_PORT = $gatewayPort
    $env:GATEWAY_JWT_PUBLIC_KEY_PATH = $DevPublicKey

    $gwProc = Start-Process -FilePath "java" `
        -ArgumentList @("-jar", "`"$GatewayJar`"") `
        -WorkingDirectory $RepoRoot `
        -RedirectStandardOutput $gwOutLog `
        -RedirectStandardError $gwErrLog `
        -NoNewWindow `
        -PassThru

    $gwReady = $false
    for ($i = 0; $i -lt 60; $i++) {
        if ($gwProc.HasExited) {
            $gwProc.Refresh()
            throw "El Gateway terminó inesperadamente (exit $($gwProc.ExitCode))."
        }
        try {
            $r = Invoke-WebRequest -Uri "http://127.0.0.1:$gatewayPort/actuator/health" -UseBasicParsing -TimeoutSec 2
            if ($r.StatusCode -eq 200) {
                $gwReady = $true
                break
            }
        } catch {
            Start-Sleep -Seconds 1
        }
    }
    if (-not $gwReady) { throw "Timeout esperando Gateway en :$gatewayPort." }

    Write-Host "[5/6] Levantando Frontend Angular dev server con proxy (:4200 -> :$gatewayPort)..."
    $ngProc = Start-Process -FilePath "cmd.exe" `
        -ArgumentList @("/c", "npx ng serve --port 4200 --host 127.0.0.1") `
        -WorkingDirectory $FrontendDir `
        -RedirectStandardOutput $ngOutLog `
        -RedirectStandardError $ngErrLog `
        -NoNewWindow `
        -PassThru

    $ngReady = $false
    for ($i = 0; $i -lt 90; $i++) {
        if ($ngProc.HasExited) { throw "ng serve terminó inesperadamente (exit $($ngProc.ExitCode))." }
        try {
            $r = Invoke-WebRequest -Uri "http://127.0.0.1:4200/" -UseBasicParsing -TimeoutSec 2
            if ($r.StatusCode -eq 200 -and $r.Content -match "app-root") {
                $ngReady = $true
                break
            }
        } catch {
            Start-Sleep -Seconds 1
        }
    }
    if (-not $ngReady) { throw "Timeout esperando Frontend Angular en :4200." }

    Write-Host "[6/6] Ejecutando aserciones Walking Skeleton E2E vía http://127.0.0.1:4200..."

    # 1. Shell HTML en Frontend
    $homeResp = Invoke-WebRequest -Uri "http://127.0.0.1:4200/" -UseBasicParsing
    if ($homeResp.StatusCode -ne 200) { throw "GET / devolvió $($homeResp.StatusCode)." }

    # 2. Frontend -> Proxy -> Gateway /actuator/health (Redis UP + X-Correlation-Id echo)
    $corrHealth = "smoke-f0-health-$runId"
    $healthResp = Invoke-WebRequest -Uri "http://127.0.0.1:4200/actuator/health" `
        -Headers @{ "X-Correlation-Id" = $corrHealth } `
        -UseBasicParsing
    if ($healthResp.StatusCode -ne 200) { throw "GET /actuator/health devolvió $($healthResp.StatusCode)." }

    $echoHealthCid = $healthResp.Headers["X-Correlation-Id"]
    if ($echoHealthCid -ne $corrHealth) {
        throw "X-Correlation-Id esperado '$corrHealth' en response header de /actuator/health, recibido '$echoHealthCid'."
    }

    $healthBodyStr = if ($healthResp.Content -is [byte[]]) {
        [Text.Encoding]::UTF8.GetString($healthResp.Content)
    } else {
        [string]$healthResp.Content
    }
    $healthJson = $healthBodyStr | ConvertFrom-Json
    if ($healthJson.status -ne "UP") {
        throw "Actuator health status != UP: $($healthJson.status)"
    }
    if ($healthJson.components.redis.status -ne "UP") {
        throw "Actuator Redis component status != UP: $($healthJson.components.redis.status)"
    }

    # 3. Sin JWT -> 401
    $unauthStatus = 0
    try {
        $null = Invoke-WebRequest -Uri "http://127.0.0.1:4200/api/v1/gateway/ping-auth" -UseBasicParsing
        $unauthStatus = 200
    } catch [System.Net.WebException] {
        if ($null -ne $_.Exception.Response) {
            $unauthStatus = [int]([System.Net.HttpWebResponse]$_.Exception.Response).StatusCode
        }
    }
    if ($unauthStatus -ne 401) {
        throw "Se esperaba 401 en /api/v1/gateway/ping-auth sin JWT, recibido $unauthStatus."
    }

    # 4. Con JWT RS256 + AntiSpoofing + X-Correlation-Id vía Frontend proxy
    $corrAuth = "smoke-f0-auth-$runId"
    $authResp = Invoke-WebRequest -Uri "http://127.0.0.1:4200/api/v1/gateway/ping-auth" `
        -Headers @{
            "Authorization"    = "Bearer $jwtToken"
            "X-Correlation-Id" = $corrAuth
            "X-User-Id"        = "spoofed-user"
            "X-User-Role"      = "SUPERADMIN"
            "X-Gateway-Secret" = "spoofed-secret"
        } `
        -UseBasicParsing
    if ($authResp.StatusCode -ne 200) { throw "GET /ping-auth autenticado devolvió $($authResp.StatusCode)." }

    $echoAuthCid = $authResp.Headers["X-Correlation-Id"]
    if ($echoAuthCid -ne $corrAuth) {
        throw "X-Correlation-Id esperado '$corrAuth' en response header de /ping-auth, recibido '$echoAuthCid'."
    }

    $authBodyStr = if ($authResp.Content -is [byte[]]) {
        [Text.Encoding]::UTF8.GetString($authResp.Content)
    } else {
        [string]$authResp.Content
    }
    $authJson = $authBodyStr | ConvertFrom-Json
    if ($authJson.status -ne "AUTHENTICATED" -or $authJson.userId -ne "dev-admin-1" -or $authJson.role -ne "ADMIN") {
        throw "Payload /ping-auth inesperado: $authBodyStr"
    }
    if ($authJson.spoofedHeaderPresent -ne $false) {
        throw "AntiSpoofingHeadersFilter falló: spoofedHeaderPresent=$($authJson.spoofedHeaderPresent)"
    }

    # 5. Propagación X-Correlation-Id en logs JSON del Gateway
    Start-Sleep -Milliseconds 400
    $gwLogsRaw = Get-Content -Path $gwOutLog -Raw
    if ($gwLogsRaw -notmatch [regex]::Escape($corrHealth)) {
        throw "No se encontró '$corrHealth' en los logs JSON del Gateway."
    }
    if ($gwLogsRaw -notmatch [regex]::Escape($corrAuth)) {
        throw "No se encontró '$corrAuth' en los logs JSON del Gateway."
    }

    Write-Host ""
    Write-Host "[PASS] Walking Skeleton F0.5 verificado end-to-end:"
    Write-Host "  - Frontend Angular (:4200) -> proxy -> Gateway (:8080)"
    Write-Host "  - /actuator/health: status=$($healthJson.status), redis=$($healthJson.components.redis.status)"
    Write-Host "  - /api/v1/gateway/ping-auth: 401 sin JWT / 200 con JWT RS256 local (spoofedHeaderPresent=false)"
    Write-Host "  - X-Correlation-Id propagado en headers HTTP y logs JSON ($corrHealth, $corrAuth)"
} catch {
    $failed = $true
    Write-Host ""
    Write-Host "[FAIL] $($_.Exception.Message)" -ForegroundColor Red
    if (Test-Path $gwOutLog) {
        Write-Host "--- Gateway stdout (últimas 30 líneas) ---"
        Get-Content $gwOutLog -Tail 30 | Out-Host
    }
    if (Test-Path $gwErrLog) {
        $errLines = Get-Content $gwErrLog -Tail 30
        if ($errLines) {
            Write-Host "--- Gateway stderr (últimas 30 líneas) ---"
            $errLines | Out-Host
        }
    }
    if (Test-Path $ngErrLog) {
        $ngErrLines = Get-Content $ngErrLog -Tail 30
        if ($ngErrLines) {
            Write-Host "--- Angular stderr (últimas 30 líneas) ---"
            $ngErrLines | Out-Host
        }
    }
} finally {
    Stop-ProcessTree -Process $ngProc
    Stop-ProcessTree -Process $gwProc
    Start-Sleep -Milliseconds 400
    foreach ($f in @($gwOutLog, $gwErrLog, $ngOutLog, $ngErrLog)) {
        if (Test-Path $f) {
            Remove-Item -Path $f -Force -ErrorAction SilentlyContinue
        }
    }
}

if ($failed) {
    exit 1
}
exit 0
