# Undo the 2026-11-16 changes on the MiTV Stick: re-enable the packages from devices\mitv-stick\batch1.txt and
# devices\mitv-stick\batch2.txt, and put the earlier launcher theme back. Sunny TV+ was never changed, so nothing of it is undone.
# Run from PowerShell in the repo folder:  .\devices\mitv-stick\restore.ps1
param([string]$TvHost = $env:TV_HOST)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location $repo
. "$repo\scripts\personal-settings.ps1"
$settings = Get-PersonalSettings mitv
if (-not $TvHost -and $settings) { $TvHost = $settings.host }
if (-not $TvHost) { throw 'pass -TvHost <stick ip> or see .personal_info\README.md' }
# Google's adb from tv-cleanup.zip, which this stick trusts. Point this at your own copy if the zip is extracted elsewhere.
$adb = if ($settings -and $settings.adb_path) { $settings.adb_path } else { "$env:USERPROFILE\Documents\tv-cleanup\platform-tools\adb.exe" }
if (-not (Test-Path $adb)) { throw "adb.exe not found at $adb; set `$adb in this script to your platform-tools copy" }
$env:TV_ADB_BINARY = $adb
& $adb connect "${TvHost}:5555" | Out-Null
foreach ($b in 2, 1) {
    Write-Host "== restoring stick batch $b"
    & "$repo\tools\restore.ps1" -TvHost $TvHost "$repo\devices\mitv-stick\batch$b.txt" -Stock com.gathin.tvhome   # Home stays on this launcher
    if ($LASTEXITCODE -ne 0) { Write-Warning "batch $b did not restore cleanly; read the message above" }
}
# The launcher theme from before (the single round Sunny button look), saved in the backup folder.
$theme = Get-ChildItem "$repo\backup\mitv-*\launcher-theme-config.json" | Sort-Object FullName | Select-Object -First 1
if ($theme) {
    & $adb -s "${TvHost}:5555" push $theme.FullName /sdcard/Android/data/com.gathin.tvhome/files/config.json | Out-Null
    & $adb -s "${TvHost}:5555" shell "am force-stop com.gathin.tvhome; input keyevent HOME"
    Write-Host "Earlier theme pushed. Its round 'focus home' screen needs the old launcher build as well:"
    Write-Host "  uninstall com.gathin.tvhome, then install tv-cleanup\tvhome.apk (its own settings start fresh)."
}
