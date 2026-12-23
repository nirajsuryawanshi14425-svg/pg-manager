# Restores a PG Manager backup (Windows). Read RESTORE.md first.
# Usage: powershell -File scripts\restore.ps1 -Backup <backup.zip> [-DataDir <dir>] [-DbName pgdb3]
# The CURRENT database is copied aside first and is never deleted.
param(
    [Parameter(Mandatory = $true)][string]$Backup,
    [string]$DataDir = (Join-Path $env:USERPROFILE "pg-manager-data"),
    [string]$DbName = "pgdb3"
)
$ErrorActionPreference = "Stop"

if (-not (Test-Path $Backup)) { throw "Backup file not found: $Backup" }
if (Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -match "pg-manager|pg_manager" }) {
    throw "The app looks like it is still running. Stop it first, then run this again."
}

$work = Join-Path ([IO.Path]::GetTempPath()) ("pgrestore-" + [guid]::NewGuid())
try {
    try { Expand-Archive -Path $Backup -DestinationPath $work } catch { throw "This backup zip is damaged. Nothing was changed." }
    $found = Get-ChildItem -Path $work -Recurse -Filter "*.mv.db" | Select-Object -First 1
    if (-not $found -or $found.Length -eq 0) { throw "No database inside this backup. Nothing was changed." }

    New-Item -ItemType Directory -Force -Path $DataDir | Out-Null
    $target = Join-Path $DataDir "$DbName.mv.db"
    if (Test-Path $target) {
        $aside = Join-Path $DataDir ("before-restore-" + (Get-Date -Format "yyyyMMdd-HHmmss"))
        New-Item -ItemType Directory -Path $aside | Out-Null
        Copy-Item -Path (Join-Path $DataDir "$DbName.*") -Destination $aside
        Write-Host "Current database saved to: $aside"
    }
    Copy-Item $found.FullName "$target.restoring"
    Remove-Item -ErrorAction SilentlyContinue (Join-Path $DataDir "$DbName.trace.db"), (Join-Path $DataDir "$DbName.lock.db")
    Move-Item -Force "$target.restoring" $target
    Write-Host "Restored $Backup -> $target"
    Write-Host "Start the app and check your data. If it is wrong, copy the files from the saved folder back."
}
finally {
    if (Test-Path $work) { Remove-Item -Recurse -Force $work }
}
