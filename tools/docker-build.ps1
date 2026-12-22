# Run Gradle for this repository inside Docker, so this computer needs no JDK or Android SDK.
# Most people want scripts\build.ps1, which picks the signing key for each device; this is the engine under it.
#
# Usage: tools\docker-build.ps1 [-Tasks <gradle task>, ...] [-KeyDir <folder holding debug.keystore>]
#   tools\docker-build.ps1 -Tasks :launcher-android-tv:assembleRelease -KeyDir $HOME\.android_launchers\keys\android-tv
#   tools\docker-build.ps1 -Tasks testReleaseUnitTest,lintRelease        (every module, Docker's own key)
# The APKs land in <module>\build\outputs\apk\release\. Guide: tools/docker-build.md
param(
    [string[]]$Tasks = @('assembleRelease'),
    [string]$KeyDir = $env:HOST_KEY_DIR
)
$ErrorActionPreference = 'Stop'
$Root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$Image = if ($env:IMAGE) { $env:IMAGE } else { 'android_launchers-android-build' }
$Volume = if ($env:GRADLE_VOLUME) { $env:GRADLE_VOLUME } else { 'android_launchers-gradle' }

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw 'docker is not installed or not on PATH.' }

$keyArgs = @()
$androidHome = '/gradle/.android'
if ($KeyDir) {
    # Docker bind-mounts an absolute folder that exists, and nothing else: a relative path it reads as a volume
    # name and a missing folder it creates empty, so the build would sign with a brand new key and the install
    # over the app already on the TV would fail with INSTALL_FAILED_UPDATE_INCOMPATIBLE (docs/signing.md).
    if (-not [System.IO.Path]::IsPathRooted($KeyDir)) { throw "KeyDir=$KeyDir is not an absolute path." }
    if (-not (Test-Path -LiteralPath (Join-Path $KeyDir 'debug.keystore') -PathType Leaf)) {
        throw "No debug.keystore in $KeyDir. A build would make a new key that cannot update the app on the TV."
    }
    $keyArgs = @('-v', "${KeyDir}:/key")
    $androidHome = '/key'
}

# Windows PowerShell 5.1 turns a native command's stderr into an error record; probe with 'Continue'.
$ErrorActionPreference = 'Continue'
docker image inspect $Image *> $null
$Missing = $LASTEXITCODE -ne 0
$ErrorActionPreference = 'Stop'
# Always x86-64: the Linux AAPT2 the Android Gradle plugin downloads is published for x86-64 only.
$Platform = 'linux/amd64'
if ($Missing) {
    Write-Host "Building the $Image image once (JDK 17, Android SDK 34, build-tools 34.0.0; a few minutes)..."
    docker build --platform $Platform -t $Image (Join-Path $Root 'tools/docker')
    if ($LASTEXITCODE -ne 0) { throw 'docker build failed' }
}

docker run --rm --platform $Platform @keyArgs -v "${Root}:/repo" -v "${Volume}:/gradle" -w /repo `
    -e "ANDROID_USER_HOME=$androidHome" $Image sh ./gradlew --no-daemon --console=plain @Tasks
if ($LASTEXITCODE -ne 0) { throw 'gradle failed in the container' }

Get-ChildItem -Path $Root -Directory | ForEach-Object { Join-Path $_.FullName 'build/outputs/apk' } |
    Where-Object { Test-Path $_ } | Get-ChildItem -Recurse -Filter *.apk |
    ForEach-Object { Write-Host "APK: $($_.FullName.Substring($Root.Length + 1)) ($($_.Length) B)" }
