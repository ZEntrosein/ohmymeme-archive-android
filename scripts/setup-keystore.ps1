# Import this fork's independent release key from an explicitly selected backup.

param(
    [Parameter(Mandatory = $true)]
    [string]$Source
)

$ErrorActionPreference = "Stop"
$projectRoot = Split-Path -Parent $PSScriptRoot
$targetDir = Join-Path $projectRoot "keystore"
$targetKey = Join-Path $targetDir "archive-release.jks"
$targetProps = Join-Path $projectRoot "keystore.properties"

$srcKey = Join-Path $Source "archive-release.jks"
$srcProps = Join-Path $Source "keystore.properties"

if (-not (Test-Path $srcKey)) { throw "Keystore not found: $srcKey" }
if (-not (Test-Path $srcProps)) { throw "Properties not found: $srcProps" }
if ((Test-Path $targetKey) -or (Test-Path $targetProps)) {
    throw "Signing files already exist. Back up and review them before replacing keys."
}

New-Item -ItemType Directory -Path $targetDir -Force | Out-Null
Copy-Item -LiteralPath $srcKey -Destination $targetKey
Copy-Item -LiteralPath $srcProps -Destination $targetProps

Write-Host "Keystore copied:"
Write-Host "  $targetKey"
Write-Host "  $targetProps"
Write-Host "Both files are gitignored. Build with: .\gradlew :app:assembleRelease"
