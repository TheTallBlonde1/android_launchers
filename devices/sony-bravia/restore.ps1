# Undo everything done to the Sony BRAVIA on 2026-11-16: re-enable every disabled package and put the
# stock Google launcher back as Home. Run from PowerShell in the repo folder:
#   .\devices\sony-bravia\restore.ps1                 (address from .personal_info\tv-settings.json)
#   .\devices\sony-bravia\restore.ps1 -TvHost 192.168.1.50
# Network debugging must be on again first (Settings > Device Preferences > About: press OK on Build 7 times,
# then Developer options > USB debugging / Network debugging), and accept the prompt on the TV.
param([string]$TvHost = $env:TV_HOST)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location $repo
. "$repo\scripts\personal-settings.ps1"
if (-not $TvHost) { $TvHost = (Get-PersonalSettings sony).host }
if (-not $TvHost) { throw 'pass -TvHost <tv ip> or see .personal_info\README.md' }
# Reverse order of how the batches were applied. Each restore replays the state recorded when that batch ran;
# the last one (batch 1, recorded before any change) also puts com.google.android.tvlauncher back as Home.
foreach ($b in 8, 7, 6, 5, 4, 3, 2, 1) {
    Write-Host "== restoring batch $b"
    & "$repo\tools\restore.ps1" -TvHost $TvHost "$repo\devices\sony-bravia\batch$b.txt" -Stock com.google.android.tvlauncher
    if ($LASTEXITCODE -ne 0) { Write-Warning "batch $b did not restore cleanly; read the message above" }
}
# The voice settings cleared on 2026-11-16 (backup\voice-settings-before.txt), so the Assistant works again.
$py = "$repo\tools\venv\Scripts\python.exe"
$env:TV_HOST = $TvHost
& $py "$repo\tools\tv.py" "settings put secure voice_interaction_service com.google.android.katniss/.search.serviceapi.KatnissVoiceInteractionService"
& $py "$repo\tools\tv.py" "settings put secure voice_recognition_service com.google.android.katniss/com.google.android.apps.gsa.binaries.tv.serviceapi.KatnissRecognitionService"
& $py "$repo\tools\tv.py" "settings put secure enabled_input_methods com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME:com.google.android.katniss/com.google.android.voicesearch.ime.VoiceInputMethodService"
Write-Host "Optional, apps added on 2026-11-16 (all removable, none came with the TV):"
Write-Host "  tools\venv\Scripts\python tools\tv.py 'pm uninstall com.gathin.tvhome'     # the launcher"
Write-Host "  tools\venv\Scripts\python tools\tv.py 'pm uninstall com.gathin.tvwifi'     # the Wi-Fi screen"
Write-Host "  tools\venv\Scripts\python tools\tv.py 'pm uninstall ch.protonvpn.android'  # Proton VPN"
