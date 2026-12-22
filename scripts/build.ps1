# Build the apps in Docker, each signed with the key of the device it belongs to.
#
#   .\scripts\build.ps1                        everything: android-tv, android-stick, internet
#   .\scripts\build.ps1 -Target android-tv           one of: android-tv, android-stick, internet (its old name wifi works too), all
#   .\scripts\build.ps1 -Check                 also run unit tests and lint (what CI runs)
#   .\scripts\build.ps1 -Clean                 start from a clean build
#
# APKs: launcher-android-tv\build\outputs\apk\release\, launcher-android-stick\..., and Set Internet's two builds in
# set-internet\build\outputs\apk\tv\release\ (the TVs) and set-internet\build\outputs\apk\phone\release\ (phones).
# Keys live in ~\.android_launchers\keys\<android-tv|android-stick>\debug.keystore (docs/signing.md). Docker Desktop must be running.
param(
    [ValidateSet('all', 'android-tv', 'android-stick', 'internet', 'wifi')][string]$Target = 'all',
    [switch]$Check,
    [switch]$Clean
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$keys = Join-Path $HOME '.android_launchers\keys'

# One Gradle run per signing key. Set Internet (TV and phone builds) is signed with the Android TV key, as the Wi-Fi app it
# grew from always was, so it still updates the copy installed on the TVs.
$tv = @()
if ($Target -in 'all', 'android-tv') { $tv += 'launcher-android-tv' }
if ($Target -in 'all', 'internet', 'wifi') { $tv += 'set-internet' }
$stick = @()
if ($Target -in 'all', 'android-stick') { $stick += 'launcher-android-stick' }

function Invoke-Build([string]$Key, [string[]]$Modules) {
    if ($Modules.Count -eq 0) { return }
    $tasks = @()
    if ($Clean) { $tasks += $Modules | ForEach-Object { ":${_}:clean" } }
    if ($Check) {
        $tasks += $Modules | ForEach-Object {
            # set-internet has two flavours (tv, phone): its lint and unit tests are named per flavour.
            if ($_ -eq 'set-internet') { ':set-internet:testTvReleaseUnitTest', ':set-internet:lintTvRelease', ':set-internet:lintPhoneRelease' }
            else { ":${_}:lintRelease" }
        }
        if ($Modules | Where-Object { $_ -like 'launcher-*' }) {
            $tasks += ':launcher-core:testReleaseUnitTest', ':launcher-core:lintRelease'
        }
    }
    $tasks += $Modules | ForEach-Object { ":${_}:assembleRelease" }
    Write-Host "== $($Modules -join ', ') (key: $Key)"
    & (Join-Path $repo 'tools\docker-build.ps1') -Tasks ($tasks | Select-Object -Unique) -KeyDir (Join-Path $keys $Key)
}

Invoke-Build 'android-tv' $tv
Invoke-Build 'android-stick' $stick
