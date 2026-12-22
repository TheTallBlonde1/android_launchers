# Push your own launcher settings to a device: devices\<device>\theme.json (if any) with the "launcher" block of
# .personal_info\<tv|stick>-settings.json laid over it.
#
# Usage: scripts\push-settings.ps1 -Device android-tv|android-stick [-TvHost 192.168.1.50]
param(
    [Parameter(Mandatory)][ValidateSet('android-tv', 'android-stick')][string]$Device,
    [string]$TvHost = $env:TV_HOST
)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\personal-settings.ps1"
$repo = Split-Path -Parent $PSScriptRoot
$settings = Get-PersonalSettings $Device
if (-not $settings) { throw 'no settings file; see .personal_info\README.md' }
if (-not $TvHost) { $TvHost = $settings.host }
if (-not $TvHost) { throw 'pass -TvHost <tv ip> or set "host" in your settings file' }
if ($settings.adb_port) { $env:TV_PORT = "$($settings.adb_port)" }

$folder = if ($Device -eq 'android-tv') { 'android-tv' } else { 'android-stick' }
$config = [ordered]@{}
$theme = Join-Path $repo "devices\$folder\theme.json"
if (Test-Path -LiteralPath $theme) {
    (Get-Content -LiteralPath $theme -Raw -Encoding UTF8 | ConvertFrom-Json).PSObject.Properties | ForEach-Object { $config[$_.Name] = $_.Value }
}
if ($settings.launcher) { $settings.launcher.PSObject.Properties | ForEach-Object { $config[$_.Name] = $_.Value } }
if ($config.Count -eq 0) { Write-Host 'Nothing to push.'; exit 0 }

$out = Join-Path $repo ".personal_info\generated\$folder"
New-Item -ItemType Directory -Force -Path $out | Out-Null
[IO.File]::WriteAllText((Join-Path $out 'config.json'), (ConvertTo-Json -InputObject $config -Depth 10), (New-Object System.Text.UTF8Encoding $false))
& "$repo\tools\theme.ps1" -TvHost $TvHost $out
exit $LASTEXITCODE
