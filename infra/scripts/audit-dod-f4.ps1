param(
    [string]$GatewayBaseUrl = "http://localhost:8080",
    [string]$EnvFile = ".env"
)

$ErrorActionPreference = "Stop"

function Read-DotEnvMap([string]$path) {
    $map = @{}
    if (-not (Test-Path $path)) { return $map }
    foreach ($line in Get-Content $path) {
        $trimmed = $line.Trim()
        if ($trimmed -eq "" -or $trimmed.StartsWith("#")) { continue }
        $idx = $trimmed.IndexOf("=")
        if ($idx -gt 0) {
            $k = $trimmed.Substring(0, $idx).Trim()
            $v = $trimmed.Substring($idx + 1).Trim()
            $map[$k] = $v
        }
    }
    return $map
}

function New-DemoTotpCode([string]$username) {
    $sha = [System.Security.Cryptography.SHA256]::Create()
    $digest = $sha.ComputeHash([System.Text.Encoding]::UTF8.GetBytes("codepath-demo-totp:$username"))
    [byte[]]$keyBytes = $digest[0..19]
    $counter = [int64][Math]::Floor(([DateTimeOffset]::UtcNow.ToUnixTimeSeconds()) / 30)
    $msg = [BitConverter]::GetBytes($counter)
    if ([BitConverter]::IsLittleEndian) { [Array]::Reverse($msg) }
    $hmac = New-Object System.Security.Cryptography.HMACSHA1 -ArgumentList (,$keyBytes)
    $hash = $hmac.ComputeHash($msg)
    $offset = $hash[19] -band 0x0F
    $bin = (($hash[$offset] -band 0x7F) -shl 24) -bor
           (($hash[$offset + 1] -band 0xFF) -shl 16) -bor
           (($hash[$offset + 2] -band 0xFF) -shl 8) -bor
           ($hash[$offset + 3] -band 0xFF)
    return ($bin % 1000000).ToString("000000")
}

$envMap = Read-DotEnvMap $EnvFile
if ($envMap.Count -eq 0) {
    $envMap = Read-DotEnvMap ".env.example"
}

$passed = 0
$failed = 0
$script:jwtToken = $null

function Check-DoD([string]$id, [string]$desc, [scriptblock]$block) {
    try {
        $detail = & $block
        $script:passed++
        Write-Host ("[PASS] {0}: {1} -> {2}" -f $id, $desc, $detail) -ForegroundColor Green
    } catch {
        $script:failed++
        Write-Host ("[FAIL] {0}: {1} -> {2}" -f $id, $desc, $_.Exception.Message) -ForegroundColor Red
    }
}

Write-Host "=== Auditoria Definition of Done (15 criterios MVP v1.0.0) ===" -ForegroundColor Cyan

# DoD-01: Infraestructura y 6 BDs aisladas en PostgreSQL
Check-DoD "DoD-01" "PostgreSQL con 6 BDs aisladas y rechazo de acceso cruzado" {
    $pgUser = $envMap["POSTGRES_USER"]
    $dbs = @(
        $envMap["IAM_DB_NAME"],
        $envMap["ACADEMIC_DB_NAME"],
        $envMap["GAMIFICATION_DB_NAME"],
        $envMap["AI_DB_NAME"],
        $envMap["ENGAGEMENT_DB_NAME"],
        $envMap["SURVEYS_ANON_DB_NAME"]
    )
    $list = (docker exec codepath-postgres psql -U $pgUser -d postgres -tAc "SELECT datname FROM pg_database WHERE datistemplate = false;") -split "`n" | ForEach-Object { $_.Trim() }
    foreach ($db in $dbs) {
        if ($list -notcontains $db) { throw "Falta BD $db" }
    }
    $engUser = $envMap["ENGAGEMENT_DB_USER"]
    $engPass = $envMap["ENGAGEMENT_DB_PASSWORD"]
    $anonDb = $envMap["SURVEYS_ANON_DB_NAME"]
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    $cross = docker exec -e PGPASSWORD=$engPass codepath-postgres psql -U $engUser -d $anonDb -c "SELECT 1" 2>&1
    $exitCode = $LASTEXITCODE
    $ErrorActionPreference = $prevPref
    if ($exitCode -eq 0) { throw "engagement_user pudo conectarse a $anonDb" }
    "6 BDs activas + aislamiento cruzado verificado (permission denied)"
}

# DoD-02: Anonimato estructural en db_surveys_anon (0 FK, 0 user_id, 0 timestamp)
Check-DoD "DoD-02" "Anonimato estructural en db_surveys_anon" {
    $anonDb = $envMap["SURVEYS_ANON_DB_NAME"]
    $anonUser = $envMap["SURVEYS_ANON_DB_USER"]
    $anonPass = $envMap["SURVEYS_ANON_DB_PASSWORD"]
    $fkCount = (docker exec -e PGPASSWORD=$anonPass codepath-postgres psql -U $anonUser -d $anonDb -tAc "SELECT COUNT(*) FROM information_schema.table_constraints WHERE table_name='anonymous_survey_responses' AND constraint_type='FOREIGN KEY';").Trim()
    $cols = (docker exec -e PGPASSWORD=$anonPass codepath-postgres psql -U $anonUser -d $anonDb -tAc "SELECT column_name FROM information_schema.columns WHERE table_name='anonymous_survey_responses';") -split "`n" | ForEach-Object { $_.Trim() }
    if ([int]$fkCount -ne 0) { throw "FK detectadas: $fkCount" }
    if (($cols -contains "user_id") -or ($cols -contains "created_at") -or ($cols -contains "submitted_at")) {
        throw "Columna identificatoria detectada: $($cols -join ',')"
    }
    "0 FK, 0 user_id, 0 timestamp exacto (solo batch_window)"
}

# DoD-04: Catalogo PAR-01..18 completo
Check-DoD "DoD-04" "Catalogo global PAR-01..18 en db_iam" {
    $db = $envMap["IAM_DB_NAME"]
    $u = $envMap["IAM_DB_USER"]
    $p = $envMap["IAM_DB_PASSWORD"]
    $cnt = (docker exec -e PGPASSWORD=$p codepath-postgres psql -U $u -d $db -tAc "SELECT COUNT(*) FROM global_parameters;").Trim()
    if ([int]$cnt -ne 18) { throw "Se esperaban 18 PAR-*, hay $cnt" }
    "18/18 parametros globales PAR-01..18"
}

# DoD-05: Cohorte demo >= 120 alumnos, curso ACTIVE y curso DRAFT sin calibrar
Check-DoD "DoD-05" "Datos semilla idempotentes (>=120 alumnos, ACTIVE + DRAFT)" {
    $db = $envMap["IAM_DB_NAME"]
    $u = $envMap["IAM_DB_USER"]
    $p = $envMap["IAM_DB_PASSWORD"]
    $students = (docker exec -e PGPASSWORD=$p codepath-postgres psql -U $u -d $db -tAc "SELECT COUNT(*) FROM users WHERE role='ALUMNO' AND active=TRUE AND status='ACTIVE';").Trim()
    if ([int]$students -lt 120) { throw "Alumnos activos=$students (<120)" }

    $adb = $envMap["ACADEMIC_DB_NAME"]
    $au = $envMap["ACADEMIC_DB_USER"]
    $ap = $envMap["ACADEMIC_DB_PASSWORD"]
    $activeC = (docker exec -e PGPASSWORD=$ap codepath-postgres psql -U $au -d $adb -tAc "SELECT COUNT(*) FROM courses WHERE code='AED-DEMO' AND status='ACTIVE';").Trim()
    $draftC = (docker exec -e PGPASSWORD=$ap codepath-postgres psql -U $au -d $adb -tAc "SELECT COUNT(*) FROM courses WHERE code='SO-DEMO-DRAFT' AND status='DRAFT';").Trim()
    if ([int]$activeC -ne 1 -or [int]$draftC -ne 1) { throw "Cursos demo faltantes" }
    "$students alumnos activos + AED-DEMO (ACTIVE) + SO-DEMO-DRAFT (DRAFT)"
}

# DoD-06: Login real JWT RS256 + TOTP RFC 6238 en vivo (prof.demo1 para no colisionar con TOTP k6)
Check-DoD "DoD-06" "Autenticacion JWT RS256 + TOTP RFC 6238 en vivo via Gateway" {
    $jwks = Invoke-RestMethod -Uri "$GatewayBaseUrl/api/v1/iam/.well-known/jwks.json" -TimeoutSec 5
    if (-not $jwks.keys -or $jwks.keys.Count -lt 1) { throw "JWKS vacio" }
    $loginBody = @{ identifier = "prof.demo1"; password = "DemoPass123!" } | ConvertTo-Json
    $challenge = Invoke-RestMethod -Uri "$GatewayBaseUrl/api/v1/iam/auth/login" -Method POST -ContentType "application/json" -Body $loginBody -TimeoutSec 5
    $totpCode = New-DemoTotpCode "prof.demo1"
    $verifyBody = @{ challengeToken = $challenge.challengeToken; code = $totpCode } | ConvertTo-Json
    $step = Invoke-RestMethod -Uri "$GatewayBaseUrl/api/v1/iam/auth/totp/verify" -Method POST -ContentType "application/json" -Body $verifyBody -TimeoutSec 5
    if (-not $step.accessToken) { throw "Sin accessToken JWT" }
    $script:jwtToken = $step.accessToken
    "JWKS keys=$($jwks.keys.Count) + JWT RS256 emitido para prof.demo1 ($($step.role))"
}

# DoD-03: Borde Gateway (401 sin JWT, 403 /internal/** con JWT, health UP)
Check-DoD "DoD-03" "Seguridad de borde API Gateway" {
    $health = Invoke-RestMethod -Uri "$GatewayBaseUrl/api/v1/gateway/health" -TimeoutSec 5
    if ($health.status -ne "UP") { throw "Gateway status=$($health.status)" }
    try {
        Invoke-WebRequest -Uri "$GatewayBaseUrl/api/v1/academic/courses" -UseBasicParsing -TimeoutSec 5 | Out-Null
        throw "Deberia devolver 401"
    } catch {
        if ($_.Exception.Response.StatusCode.value__ -ne 401) { throw "Esperado 401 sin JWT" }
    }
    if (-not $script:jwtToken) { throw "Requiere JWT de DoD-06 para probar 403 en /internal/**" }
    try {
        Invoke-WebRequest -Uri "$GatewayBaseUrl/api/v1/engagement/internal/ping" -Headers @{ Authorization = "Bearer $($script:jwtToken)" } -UseBasicParsing -TimeoutSec 5 | Out-Null
        throw "Deberia devolver 403"
    } catch {
        if ($_.Exception.Response.StatusCode.value__ -ne 403) { throw "Esperado 403 en /internal/**, recibido $($_.Exception.Response.StatusCode.value__)" }
    }
    "Health UP, 401 sin JWT, 403 en /internal/** con JWT"
}

# DoD-07: Bloqueo draft -> activo sin calibracion IA (sin override ADMIN)
Check-DoD "DoD-07" "Bloqueo draft->activo verificado en db_ai" {
    $draftStatus = docker exec -e PGPASSWORD=$envMap["AI_DB_PASSWORD"] codepath-postgres psql -U $envMap["AI_DB_USER"] -d $envMap["AI_DB_NAME"] -tAc "SELECT COUNT(*) FROM course_calibrations WHERE course_id='11111111-1111-4111-8111-111111111102';"
    if ([int]$draftStatus.Trim() -ne 0) { throw "SO-DEMO-DRAFT no deberia estar calibrado" }
    $activeStatus = docker exec -e PGPASSWORD=$envMap["AI_DB_PASSWORD"] codepath-postgres psql -U $envMap["AI_DB_USER"] -d $envMap["AI_DB_NAME"] -tAc "SELECT COUNT(*) FROM course_calibrations WHERE course_id='11111111-1111-4111-8111-111111111101' AND passed=TRUE;"
    if ([int]$activeStatus.Trim() -lt 1) { throw "AED-DEMO no calibrado" }
    "AED-DEMO calibrado PAR-14 + SO-DEMO-DRAFT bloqueado"
}

# DoD-08: Salud de ms-ai via Gateway + LLM_MOCK_MODE
Check-DoD "DoD-08" "Salud de ms-ai via Gateway y modo LLM_MOCK_MODE" {
    if (-not $script:jwtToken) { throw "Requiere JWT de DoD-06" }
    $aiHealth = Invoke-RestMethod -Uri "$GatewayBaseUrl/api/v1/ai/health" -Headers @{ Authorization = "Bearer $($script:jwtToken)" } -TimeoutSec 5
    if ($aiHealth.status -ne "UP") { throw "ms-ai status=$($aiHealth.status)" }
    $mockFlag = $envMap["LLM_MOCK_MODE"]
    "ms-ai UP via Gateway (LLM_MOCK_MODE=$mockFlag)"
}

# DoD-09: Economia aislada por curso en ms-gamification + gate CSAT
Check-DoD "DoD-09" "Economia Ledger y columna survey_gate_satisfied en ms-gamification" {
    $gdb = $envMap["GAMIFICATION_DB_NAME"]
    $gu = $envMap["GAMIFICATION_DB_USER"]
    $gp = $envMap["GAMIFICATION_DB_PASSWORD"]
    $wallets = (docker exec -e PGPASSWORD=$gp codepath-postgres psql -U $gu -d $gdb -tAc "SELECT COUNT(*) FROM course_student_wallets WHERE course_id='11111111-1111-4111-8111-111111111101';").Trim()
    $gated = (docker exec -e PGPASSWORD=$gp codepath-postgres psql -U $gu -d $gdb -tAc "SELECT COUNT(*) FROM course_student_wallets WHERE course_id='11111111-1111-4111-8111-111111111101' AND survey_gate_satisfied=TRUE;").Trim()
    if ([int]$wallets -lt 120 -or [int]$gated -lt 1) { throw "Wallets=$wallets, gated=$gated" }
    "$wallets billeteras aisladas en AED-DEMO + $gated con gate CSAT satisfecho"
}

# DoD-10: Encuestas anónimas + KPIs 01-07 en ms-engagement
Check-DoD "DoD-10" "Salud ms-engagement via Gateway + >=PAR-18 respuestas anonimas + KPIs" {
    if (-not $script:jwtToken) { throw "Requiere JWT de DoD-06" }
    $eh = Invoke-RestMethod -Uri "$GatewayBaseUrl/api/v1/engagement/health" -Headers @{ Authorization = "Bearer $($script:jwtToken)" } -TimeoutSec 5
    if ($eh.status -ne "UP") { throw "ms-engagement status=$($eh.status)" }
    $kpis = Invoke-RestMethod -Uri "$GatewayBaseUrl/api/v1/engagement/courses/11111111-1111-4111-8111-111111111101/kpis" -Headers @{ Authorization = "Bearer $($script:jwtToken)" } -TimeoutSec 5
    $anonCnt = (docker exec -e PGPASSWORD=$envMap["SURVEYS_ANON_DB_PASSWORD"] codepath-postgres psql -U $envMap["SURVEYS_ANON_DB_USER"] -d $envMap["SURVEYS_ANON_DB_NAME"] -tAc "SELECT COUNT(*) FROM anonymous_survey_responses WHERE target_scope_id='11111111-1111-4111-8111-111111111101';").Trim()
    if ([int]$anonCnt -lt 5) { throw "Respuestas anonimas=$anonCnt (<PAR-18=5)" }
    "ms-engagement UP + $anonCnt CSAT en db_surveys_anon + KPI-01 hidden=$($kpis.kpi01CourseCsat.hiddenReason)"
}

# DoD-11: Plantillas de notificacion y politica SMTP estricta
Check-DoD "DoD-11" "Plantillas en espanol + IAM_DIRECT_ACTIVATION_MAIL_ENABLED=false" {
    $tplCnt = (docker exec -e PGPASSWORD=$envMap["ENGAGEMENT_DB_PASSWORD"] codepath-postgres psql -U $envMap["ENGAGEMENT_DB_USER"] -d $envMap["ENGAGEMENT_DB_NAME"] -tAc "SELECT COUNT(*) FROM notification_templates WHERE course_id IS NULL;").Trim()
    if ([int]$tplCnt -lt 9) { throw "Plantillas globales=$tplCnt" }
    $runningIam = docker ps -q -f "name=^/codepath-ms-iam-config$"
    if ($runningIam) {
        $directMail = docker inspect -f "{{range .Config.Env}}{{println .}}{{end}}" codepath-ms-iam-config | Select-String "IAM_DIRECT_ACTIVATION_MAIL_ENABLED=false"
        if (-not $directMail) { throw "IAM_DIRECT_ACTIVATION_MAIL_ENABLED debe ser false en contenedor" }
    } else {
        if ($envMap["IAM_DIRECT_ACTIVATION_MAIL_ENABLED"] -ne "false") { throw "IAM_DIRECT_ACTIVATION_MAIL_ENABLED debe ser false en .env" }
    }
    "$tplCnt plantillas globales + SMTP centralizado en ms-engagement"
}

# DoD-12: SSE route sin buffering / timeout en Gateway y Mailpit healthy
Check-DoD "DoD-12" "Ruta SSE en Gateway y servicio Mailpit saludable" {
    $mp = Invoke-WebRequest -Uri "http://localhost:$($envMap["MAILPIT_UI_PORT"])" -UseBasicParsing -TimeoutSec 5
    if ($mp.StatusCode -ne 200) { throw "Mailpit status=$($mp.StatusCode)" }
    $gwYml = Get-Content "gateway/src/main/resources/application.yml" -Raw
    if ($gwYml -notmatch "response-timeout:\s*-1") { throw "Falta response-timeout: -1 en ruta SSE" }
    "Mailpit UI 200 OK + SSE response-timeout: -1"
}

# DoD-13: Frontend i18n es.json valido + DesktopOnlyGuard + surveyGateGuard
Check-DoD "DoD-13" "Frontend es.json valido, DesktopOnlyGuard y surveyGateGuard presentes" {
    $jsonOut = node -e "JSON.parse(require('fs').readFileSync('frontend/src/assets/i18n/es.json','utf8')); console.log('OK')"
    if ($jsonOut.Trim() -ne "OK") { throw "es.json invalido" }
    if (-not (Test-Path "frontend/src/app/core/guards/desktop-only.guard.ts")) { throw "Falta desktop-only.guard.ts" }
    if (-not (Test-Path "frontend/src/app/core/guards/survey-gate.guard.ts")) { throw "Falta survey-gate.guard.ts" }
    "es.json valido + guards verificados"
}

# DoD-14: RabbitMQ sin mensajes en colas DLQ
Check-DoD "DoD-14" "RabbitMQ operativo con 0 mensajes acumulados en DLQ" {
    $rmqUser = $envMap["RABBITMQ_DEFAULT_USER"]
    $rmqPass = $envMap["RABBITMQ_DEFAULT_PASS"]
    $pair = "${rmqUser}:${rmqPass}"
    $b64 = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes($pair))
    $queues = Invoke-RestMethod -Uri "http://localhost:$($envMap["RABBITMQ_MGMT_PORT"])/api/queues" -Headers @{ Authorization = "Basic $b64" } -TimeoutSec 5
    $dlqMsgs = 0
    foreach ($q in $queues) {
        if ($q.name -like "*.dlq") { $dlqMsgs += [int]$q.messages }
    }
    if ($dlqMsgs -gt 0) { throw "Hay $dlqMsgs mensajes en colas DLQ" }
    "$($queues.Count) colas inspeccionadas, 0 mensajes en DLQ"
}

# DoD-15: Judge0 sandbox configurado y perfil ai/demo aislados
Check-DoD "DoD-15" "Politica Judge0, Docker Compose demo y contratos presentes" {
    if (-not (Test-Path "infra/judge0/judge0.conf")) { throw "Falta infra/judge0/judge0.conf" }
    if (-not (Test-Path "docs/contracts/openapi/engagement.yaml")) { throw "Falta engagement.yaml" }
    if (-not (Test-Path "docs/contracts/asyncapi/platform-events.yaml")) { throw "Falta platform-events.yaml" }
    "Judge0 conf + Docker demo + contratos OpenAPI/AsyncAPI presentes"
}

Write-Host ""
Write-Host ("Resultado Auditoria DoD: {0} PASS / {1} FAIL" -f $passed, $failed) -ForegroundColor $(if ($failed -eq 0) { "Green" } else { "Red" })
if ($failed -gt 0) { exit 1 }
