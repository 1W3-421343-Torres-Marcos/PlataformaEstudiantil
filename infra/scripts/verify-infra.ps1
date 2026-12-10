$ErrorActionPreference = "Stop"

$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..\..")
$ComposeFile = Join-Path $RepoRoot "infra\docker-compose.yml"
$EnvFile = Join-Path $RepoRoot ".env"

if (-not (Test-Path $EnvFile)) {
    throw "No se encontró .env en $RepoRoot. Copia .env.example a .env antes de ejecutar."
}

$EnvMap = @{}
Get-Content $EnvFile | ForEach-Object {
    if ($_ -match '^\s*([^#][^=]+?)=(.*)$') {
        $EnvMap[$matches[1].Trim()] = $matches[2].Trim()
    }
}

Write-Host "==> 1. Levantando stack base + perfil sandbox (Judge0)..."
docker compose -f $ComposeFile --env-file $EnvFile --profile sandbox up -d --wait
if ($LASTEXITCODE -ne 0) { throw "Falló docker compose up --profile sandbox" }

Write-Host "==> 2. Verificando estado de contenedores..."
docker compose -f $ComposeFile --env-file $EnvFile --profile sandbox ps

Write-Host "==> 3. Verificando aislamiento PostgreSQL (6 BDs + pgvector en db_ai)..."
$pgChecks = @(
    @{ Db = $EnvMap["IAM_DB_NAME"]; User = $EnvMap["IAM_DB_USER"]; Pass = $EnvMap["IAM_DB_PASSWORD"] },
    @{ Db = $EnvMap["ACADEMIC_DB_NAME"]; User = $EnvMap["ACADEMIC_DB_USER"]; Pass = $EnvMap["ACADEMIC_DB_PASSWORD"] },
    @{ Db = $EnvMap["GAMIFICATION_DB_NAME"]; User = $EnvMap["GAMIFICATION_DB_USER"]; Pass = $EnvMap["GAMIFICATION_DB_PASSWORD"] },
    @{ Db = $EnvMap["AI_DB_NAME"]; User = $EnvMap["AI_DB_USER"]; Pass = $EnvMap["AI_DB_PASSWORD"] },
    @{ Db = $EnvMap["ENGAGEMENT_DB_NAME"]; User = $EnvMap["ENGAGEMENT_DB_USER"]; Pass = $EnvMap["ENGAGEMENT_DB_PASSWORD"] },
    @{ Db = $EnvMap["SURVEYS_ANON_DB_NAME"]; User = $EnvMap["SURVEYS_ANON_DB_USER"]; Pass = $EnvMap["SURVEYS_ANON_DB_PASSWORD"] }
)

foreach ($item in $pgChecks) {
    $res = docker exec -e "PGPASSWORD=$($item.Pass)" codepath-postgres psql -U $item.User -d $item.Db -tAc "SELECT current_database();"
    if ($LASTEXITCODE -ne 0 -or $res.Trim() -ne $item.Db) {
        throw "Fallo de conexión propia en Postgres para $($item.User) -> $($item.Db)"
    }
    Write-Host "  [OK] $($item.User) accede a $($item.Db)"
}

# Acceso cruzado prohibido
$prevEap = $ErrorActionPreference
$ErrorActionPreference = "Continue"
docker exec -e "PGPASSWORD=$($EnvMap['IAM_DB_PASSWORD'])" codepath-postgres psql -U $EnvMap["IAM_DB_USER"] -d $EnvMap["ACADEMIC_DB_NAME"] -c "SELECT 1;" *> $null
$iamCrossExit = $LASTEXITCODE
docker exec -e "PGPASSWORD=$($EnvMap['ENGAGEMENT_DB_PASSWORD'])" codepath-postgres psql -U $EnvMap["ENGAGEMENT_DB_USER"] -d $EnvMap["SURVEYS_ANON_DB_NAME"] -c "SELECT 1;" *> $null
$engCrossExit = $LASTEXITCODE
$ErrorActionPreference = $prevEap

if ($iamCrossExit -eq 0) { throw "VIOLACION: iam_user pudo conectar a db_academic" }
Write-Host "  [OK] Aislamiento cruzado verificado: iam_user bloqueado en db_academic"

if ($engCrossExit -eq 0) { throw "VIOLACION: engagement_user pudo conectar a db_surveys_anon" }
Write-Host "  [OK] Aislamiento cruzado verificado: engagement_user bloqueado en db_surveys_anon"

$vec = docker exec -e "PGPASSWORD=$($EnvMap['AI_DB_PASSWORD'])" codepath-postgres psql -U $EnvMap["AI_DB_USER"] -d $EnvMap["AI_DB_NAME"] -tAc "SELECT extname FROM pg_extension WHERE extname='vector';"
if ($vec.Trim() -ne "vector") { throw "Falta extensión pgvector en db_ai" }
Write-Host "  [OK] Extensión pgvector activa en db_ai"

Write-Host "==> 4. Verificando aislamiento MongoDB..."
$aiCols = docker exec codepath-mongo mongosh --quiet -u $EnvMap["AI_MONGO_USER"] -p $EnvMap["AI_MONGO_PASSWORD"] --authenticationDatabase $EnvMap["AI_MONGO_DB"] $EnvMap["AI_MONGO_DB"] --eval "db.getCollectionNames().join(',')"
if ($LASTEXITCODE -ne 0 -or $aiCols -notmatch "transcripts") { throw "Fallo acceso ai_mongo_user a ai_transcripts" }
Write-Host "  [OK] ai_mongo_user accede a ai_transcripts ($aiCols)"

$engCols = docker exec codepath-mongo mongosh --quiet -u $EnvMap["ENGAGEMENT_MONGO_USER"] -p $EnvMap["ENGAGEMENT_MONGO_PASSWORD"] --authenticationDatabase $EnvMap["ENGAGEMENT_MONGO_DB"] $EnvMap["ENGAGEMENT_MONGO_DB"] --eval "db.getCollectionNames().join(',')"
if ($LASTEXITCODE -ne 0 -or $engCols -notmatch "chat_social" -or $engCols -notmatch "chat_academic") { throw "Fallo acceso engagement_mongo_user a engagement_chat" }
Write-Host "  [OK] engagement_mongo_user accede a engagement_chat ($engCols)"

$prevEap = $ErrorActionPreference
$ErrorActionPreference = "Continue"
docker exec codepath-mongo mongosh --quiet -u $EnvMap["AI_MONGO_USER"] -p $EnvMap["AI_MONGO_PASSWORD"] --authenticationDatabase $EnvMap["AI_MONGO_DB"] $EnvMap["ENGAGEMENT_MONGO_DB"] --eval "db.getCollectionNames()" *> $null
$mongoCrossExit = $LASTEXITCODE
$ErrorActionPreference = $prevEap
if ($mongoCrossExit -eq 0) { throw "VIOLACION: ai_mongo_user pudo leer engagement_chat" }
Write-Host "  [OK] Aislamiento Mongo verificado: ai_mongo_user bloqueado en engagement_chat"

Write-Host "==> 5. Verificando Redis..."
$pong = docker exec codepath-redis redis-cli -a $EnvMap["REDIS_PASSWORD"] ping
if ($pong.Trim() -ne "PONG") { throw "Redis no respondió PONG" }
Write-Host "  [OK] Redis respondió PONG"

Write-Host "==> 6. Verificando RabbitMQ exchanges y colas..."
$pair = "$($EnvMap['RABBITMQ_DEFAULT_USER']):$($EnvMap['RABBITMQ_DEFAULT_PASS'])"
$basicAuth = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes($pair))
$rmqHeaders = @{ Authorization = "Basic $basicAuth" }
$rmqBase = "http://127.0.0.1:$($EnvMap['RABBITMQ_MGMT_PORT'])"
$exchanges = (Invoke-RestMethod -Uri "$rmqBase/api/exchanges/%2F" -Headers $rmqHeaders).name
foreach ($ex in @("codepath.events", "codepath.retry", "codepath.dlx")) {
    if ($exchanges -notcontains $ex) { throw "Falta exchange RabbitMQ: $ex" }
}
$queues = (Invoke-RestMethod -Uri "$rmqBase/api/queues/%2F" -Headers $rmqHeaders).name
foreach ($q in @("skeleton.health.queue", "skeleton.health.retry", "skeleton.health.dlq")) {
    if ($queues -notcontains $q) { throw "Falta cola RabbitMQ: $q" }
}
Write-Host "  [OK] RabbitMQ exchanges (events/retry/dlx) y colas skeleton verificados"

Write-Host "==> 7. Verificando Mailpit..."
$mailpitInfo = Invoke-RestMethod -Uri "http://127.0.0.1:$($EnvMap['MAILPIT_UI_PORT'])/api/v1/info"
Write-Host "  [OK] Mailpit activo (versión $($mailpitInfo.Version))"

Write-Host "==> 8. Verificando Judge0 CE (--profile sandbox)..."
$j0Base = "http://127.0.0.1:$($EnvMap['JUDGE0_PORT'])"
$about = Invoke-RestMethod -Uri "$j0Base/about"
Write-Host "  [OK] Judge0 API /about respondió (versión $($about.version))"

# Prueba de ejecución real de código aislado en Judge0 (Bash/Echo)
$langs = Invoke-RestMethod -Uri "$j0Base/languages"
$bashLang = $langs | Where-Object { $_.name -like "Bash*" } | Select-Object -First 1
if ($null -ne $bashLang) {
    $body = @{ language_id = $bashLang.id; source_code = "echo ok_sandbox" } | ConvertTo-Json
    $sub = Invoke-RestMethod -Method Post -Uri "$j0Base/submissions?base64_encoded=false&wait=true" -ContentType "application/json" -Body $body
    $outText = if ($null -ne $sub.stdout) { $sub.stdout.Trim() } else { "status=$($sub.status.description) msg=$($sub.message)" }
    if ($sub.status.id -ne 3 -or $outText -ne "ok_sandbox") {
        throw "Judge0 submission fallo: status=$($sub.status.description) ($outText)"
    }
    Write-Host "  [OK] Judge0 submission procesada: status=$($sub.status.description) ($outText)"
}

Write-Host "==> 9. Deteniendo perfil sandbox (Judge0)..."
docker compose -f $ComposeFile --env-file $EnvFile --profile sandbox stop judge0-workers judge0-server judge0-db judge0-redis
if ($LASTEXITCODE -ne 0) { throw "No se pudo detener perfil sandbox" }

Write-Host "==> 10. Estado final (solo stack base ligero activo):"
docker compose -f $ComposeFile --env-file $EnvFile ps
Write-Host "[PASS] Verificación F0.1 completada con éxito."
