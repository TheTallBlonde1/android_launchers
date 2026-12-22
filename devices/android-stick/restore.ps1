# Undo the debloat on the Android stick: re-enable the packages from devices\android-stick\batch2.txt (and your own
# .personal_info\android-stick\batch1.txt, if you keep one), and put the earlier launcher theme back.
# Run from PowerShell in the repo folder:  .\devices\android-stick\restore.ps1
param([string]$TvHost = $env:TV_HOST)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location $repo
. "$repo\scripts\personal-settings.ps1"
$settings = Get-PersonalSettings android-stick
if (-not $TvHost -and $settings) { $TvHost = $settings.host }
if (-not $TvHost) { throw 'pass -TvHost <stick ip> or see .personal_info\README.md' }
# The adb this stick trusts: "adb_path" in your settings file, else adb on PATH.
$adb = if ($settings -and $settings.adb_path) { $settings.adb_path } else { (Get-Command adb -ErrorAction SilentlyContinue).Source }
if (-not $adb -or -not (Test-Path $adb)) { throw 'adb not found: set "adb_path" in .personal_info\stick-settings.json' }
$env:TV_ADB_BINARY = $adb
& $adb connect "${TvHost}:5555" | Out-Null
foreach ($list in "$repo\devices\android-stick\batch2.txt", "$repo\.personal_info\android-stick\batch1.txt") {
    if (-not (Test-Path -LiteralPath $list)) { continue }
    Write-Host "== restoring $list"
    & "$repo\tools\restore.ps1" -TvHost $TvHost $list -Stock com.gathin.tvhome   # Home stays on this launcher
    if ($LASTEXITCODE -ne 0) { Write-Warning "$list did not restore cleanly; read the message above" }
}
# The launcher theme from before, saved in the backup folder.
$theme = Get-ChildItem "$repo\backup\*\launcher-theme-config.json" | Sort-Object FullName | Select-Object -First 1
if ($theme) {
    & $adb -s "${TvHost}:5555" push $theme.FullName /sdcard/Android/data/com.gathin.tvhome/files/config.json | Out-Null
    & $adb -s "${TvHost}:5555" shell "am force-stop com.gathin.tvhome; input keyevent HOME"
    Write-Host "Earlier theme pushed. Its round 'focus home' screen needs the old launcher build as well:"
    Write-Host "  uninstall com.gathin.tvhome, then install your saved copy of it (its own settings start fresh)."
}
