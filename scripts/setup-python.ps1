# Create the Python environment the tools expect: tools\venv with the packages in tools\requirements.txt.
#
#   .\scripts\setup-python.ps1           tools\venv (what tools\*.ps1 and scripts\install-launcher.ps1 look for)
#   .\scripts\setup-python.ps1 -E2E      also makes the e2e environment for tests\device\fulltest.py (OCR), kept
#                                        OUTSIDE this folder: the cloud-sync tool renames files inside a venv
# See docs/python.md.
param([switch]$E2E)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot

function New-Venv([string]$Path, [string]$Python = 'py') {
    if (-not (Test-Path (Join-Path $Path 'Scripts\python.exe'))) {
        if ($Python -eq 'py') { & py -3 -m venv $Path } else { & $Python -m venv $Path }
        if ($LASTEXITCODE -ne 0) { throw "could not create a venv at $Path (is Python 3.10+ installed?)" }
    }
}

$tools = Join-Path $repo 'tools\venv'
New-Venv $tools
& "$tools\Scripts\python.exe" -m pip install --quiet --upgrade pip
& "$tools\Scripts\python.exe" -m pip install --quiet -r (Join-Path $repo 'tools\requirements.txt')
if ($LASTEXITCODE -ne 0) { throw 'pip install failed' }
Write-Host "tools venv ready: $tools"

if ($E2E) {
    $e2e = Join-Path $env:LOCALAPPDATA 'android_launchers\e2e-venv'
    New-Item -ItemType Directory -Force (Split-Path $e2e) | Out-Null
    New-Venv $e2e
    & "$e2e\Scripts\python.exe" -m pip install --quiet --upgrade pip
    & "$e2e\Scripts\python.exe" -m pip install --quiet -r (Join-Path $repo 'tools\requirements.txt') Pillow rapidocr-onnxruntime
    if ($LASTEXITCODE -ne 0) { throw 'pip install (e2e) failed' }
    Write-Host "e2e venv ready:   $e2e"
    Write-Host "run:  $e2e\Scripts\python.exe tests\device\fulltest.py"
}
