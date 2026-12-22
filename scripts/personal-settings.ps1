# Reads .personal_info\tv-settings.json (android-tv) or stick-settings.json (android-stick). Dot-source it, then call
# Get-PersonalSettings android-tv|android-stick. Returns $null when there is no file. See .personal_info\README.md.
function Get-PersonalSettings {
    param([Parameter(Mandatory)][ValidateSet('android-tv', 'android-stick')][string]$Device)
    $name = if ($Device -eq 'android-tv') { 'tv' } else { 'stick' }
    $path = Join-Path (Split-Path -Parent $PSScriptRoot) ".personal_info\$name-settings.json"
    if (-not (Test-Path -LiteralPath $path)) { return $null }
    Get-Content -LiteralPath $path -Raw -Encoding UTF8 | ConvertFrom-Json
}
