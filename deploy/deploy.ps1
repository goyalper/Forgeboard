# Sends the last commit to the server, builds and tests it there, then releases it.
# Usage: .\deploy\deploy.ps1 -Server 203.0.113.10 -KeyFile C:\path\to\key.key
param(
    [Parameter(Mandatory)][string]$Server,
    [Parameter(Mandatory)][string]$KeyFile,
    [string]$User = 'ubuntu'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$archive = Join-Path ([IO.Path]::GetTempPath()) 'forgeboard-src.tar.gz'

if (-not (Test-Path $KeyFile)) { throw "SSH key not found: $KeyFile" }
if (& git -C $root status --porcelain) { Write-Warning 'Only committed work is deployed. You have uncommitted changes.' }

& git -C $root archive --format=tar.gz -o $archive HEAD
if ($LASTEXITCODE -ne 0) { throw 'Could not package the source.' }

& scp -i $KeyFile $archive "${User}@${Server}:forgeboard-src.tar.gz"
if ($LASTEXITCODE -ne 0) { throw 'The upload failed.' }

$remote = 'set -e; rm -rf ~/forgeboard-build; mkdir ~/forgeboard-build; ' +
    'tar -xzf ~/forgeboard-src.tar.gz -C ~/forgeboard-build; cd ~/forgeboard-build; ' +
    'mvn -B -ntp package; sudo forgeboard-release ~/forgeboard-build/target/forgeboard-2.0.0.jar'
& ssh -i $KeyFile "${User}@${Server}" $remote
if ($LASTEXITCODE -ne 0) { throw 'The build or release failed. See the output above.' }
