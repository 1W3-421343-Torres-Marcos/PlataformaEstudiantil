param(
    [switch]$EmitToken,
    [switch]$Force,
    [string]$Subject = "dev-admin-1",
    [string]$Role = "ADMIN"
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..\..")
$KeysDir = Join-Path $RepoRoot "infra\data\dev-keys"
$ToolFile = Join-Path $PSScriptRoot "DevJwtTool.java"

if ($Force -or -not (Test-Path (Join-Path $KeysDir "jwt-public.pem"))) {
    & java $ToolFile generate $KeysDir | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Falló generación de claves RSA locales." }
}

if ($EmitToken) {
    $token = & java $ToolFile token $KeysDir $Subject $Role
    if ($LASTEXITCODE -ne 0) { throw "Falló firma de JWT RS256 de prueba." }
    Write-Output $token.Trim()
} else {
    Write-Host "Claves RSA locales listas en $KeysDir (ignoradas por .gitignore)."
}
