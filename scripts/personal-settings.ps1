# Reads .personal_info\tv-settings.json (sony) or stick-settings.json (mitv). Dot-source it, then call
# Get-PersonalSettings sony|mitv. Returns $null when there is no file. See .personal_info\README.md.
function Get-PersonalSettings {
    param([Parameter(Mandatory)][ValidateSet('sony', 'mitv')][string]$Device)
    $name = if ($Device -eq 'sony') { 'tv' } else { 'stick' }
    $path = Join-Path (Split-Path -Parent $PSScriptRoot) ".personal_info\$name-settings.json"
    if (-not (Test-Path -LiteralPath $path)) { return $null }
    Get-Content -LiteralPath $path -Raw -Encoding UTF8 | ConvertFrom-Json
}
