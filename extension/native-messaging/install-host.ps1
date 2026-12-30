# PakGrab - Native Messaging host installer for Windows
# Registers the host for Chrome, Edge, Brave, Chromium and Firefox (per-user).
#
# Usage (from the repo root or anywhere):
#   powershell -ExecutionPolicy Bypass -File extension\native-messaging\install-host.ps1
#   powershell -ExecutionPolicy Bypass -File extension\native-messaging\install-host.ps1 -DesktopBinary "C:\Path\To\PakGrab.exe"
param(
    [string]$DesktopBinary = "",
    [string]$ExtensionId = "himefljaniiinhkedhbgeagiidmicoeh"
)

$ErrorActionPreference = "Stop"

# $PSScriptRoot is the folder containing this script (works even when the script
# is called from another directory or through a function).
$ScriptDir = $PSScriptRoot
$RepoRoot = Join-Path $ScriptDir "..\.."

function Find-DesktopBinary {
    param([string]$Provided)
    if ($Provided) {
        $resolved = $Provided
        if (-not (Test-Path -LiteralPath $resolved -PathType Leaf) -and -not [System.IO.Path]::IsPathRooted($resolved)) {
            $fromScript = Join-Path $ScriptDir $resolved
            if (Test-Path -LiteralPath $fromScript -PathType Leaf) { $resolved = $fromScript }
        }
        if (Test-Path -LiteralPath $resolved -PathType Leaf) {
            return (Resolve-Path -LiteralPath $resolved).Path
        }
    }
    $repoRoot = $RepoRoot
    $candidates = @(
        (Join-Path $repoRoot "desktop\build\bin\PakGrab.exe"),
        (Join-Path $repoRoot "desktop\build\compose\binaries\main\app\PakGrab\PakGrab.exe"),
        (Join-Path $repoRoot "desktop\build\compose\binaries\main\app\PakGrab\bin\PakGrab.exe"),
        (Join-Path $env:LOCALAPPDATA "Programs\PakGrab\PakGrab.exe"),
        (Join-Path $env:ProgramFiles "PakGrab\PakGrab.exe")
    )
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path -LiteralPath $candidate -PathType Leaf)) {
            return (Resolve-Path -LiteralPath $candidate).Path
        }
    }
    return $null
}

$binary = Find-DesktopBinary -Provided $DesktopBinary
if (-not $binary) {
    Write-Error "PakGrab.exe was not found. Build the desktop app first (cd desktop; .\gradlew.bat packageMsi or createDistributable) or pass -DesktopBinary `"C:\Path\To\PakGrab.exe`"."
    exit 1
}

$hostDir = Join-Path $env:LOCALAPPDATA "PakGrab\NativeMessaging"
New-Item -ItemType Directory -Force -Path $hostDir | Out-Null

# The browser passes the extension origin and --parent-window as arguments.
# A small .cmd wrapper starts PakGrab in native-host mode (stdin/stdout only).
$wrapperPath = Join-Path $hostDir "pakgrab-native-host.cmd"
$wrapperLines = @(
    "@echo off",
    "`"$binary`" --native-host %*"
)
Set-Content -LiteralPath $wrapperPath -Value $wrapperLines -Encoding ASCII

$manifestPath = Join-Path $hostDir "com.umairdevus.pakgrab.json"
$manifest = @{
    name = "com.umairdevus.pakgrab"
    description = "PakGrab native messaging host"
    path = $wrapperPath
    type = "stdio"
    allowed_origins = @("chrome-extension://$ExtensionId/")
    allowed_extensions = @("pakgrab@umairdevus.com")
}
$manifest | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $manifestPath -Encoding UTF8

$registrations = @(
    @{ Label = "Chrome"; Key = "HKCU:\Software\Google\Chrome\NativeMessagingHosts\com.umairdevus.pakgrab" },
    @{ Label = "Edge"; Key = "HKCU:\Software\Microsoft\Edge\NativeMessagingHosts\com.umairdevus.pakgrab" },
    @{ Label = "Brave"; Key = "HKCU:\Software\BraveSoftware\Brave-Browser\NativeMessagingHosts\com.umairdevus.pakgrab" },
    @{ Label = "Chromium"; Key = "HKCU:\Software\Chromium\NativeMessagingHosts\com.umairdevus.pakgrab" },
    @{ Label = "Firefox"; Key = "HKCU:\Software\Mozilla\NativeMessagingHosts\com.umairdevus.pakgrab" }
)

foreach ($reg in $registrations) {
    New-Item -Path $reg.Key -Force | Out-Null
    Set-Item -Path $reg.Key -Value $manifestPath
    Write-Host "Registered for $($reg.Label): $($reg.Key)"
}

Write-Host ""
Write-Host "Native host manifest: $manifestPath"
Write-Host "Desktop binary:       $binary"
Write-Host "Allowed extension id: $ExtensionId"
Write-Host "Done. Restart your browser to apply."
