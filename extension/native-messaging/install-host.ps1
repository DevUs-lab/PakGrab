# PakGrab — Native Messaging host installer for Windows
# Registers the host manifest in the registry for Chrome, Edge, and Brave.

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Definition
$ManifestPath = Join-Path $ScriptDir 'com.umairdevus.pakgrab.json'

# Update the "path" field — edit to match your installation:
$DesktopBinary = Join-Path $ScriptDir '..\..\desktop\build\bin\PakGrab.exe'
$manifest = Get-Content $ManifestPath -Raw | ConvertFrom-Json
$manifest.path = $DesktopBinary
$manifest | ConvertTo-Json -Depth 10 | Set-Content $ManifestPath -Encoding UTF8

$RegValue = $ManifestPath

# Chrome
$ChromeKey = 'HKCU:\Software\Google\Chrome\NativeMessagingHosts\com.umairdevus.pakgrab'
New-Item -Path $ChromeKey -Force | Out-Null
Set-ItemProperty -Path $ChromeKey -Name '(default)' -Value $RegValue
Write-Host "Registered for Chrome: $ChromeKey"

# Edge
$EdgeKey = 'HKCU:\Software\Microsoft\Edge\NativeMessagingHosts\com.umairdevus.pakgrab'
New-Item -Path $EdgeKey -Force | Out-Null
Set-ItemProperty -Path $EdgeKey -Name '(default)' -Value $RegValue
Write-Host "Registered for Edge: $EdgeKey"

# Brave
$BraveKey = 'HKCU:\Software\BraveSoftware\Brave-Browser\NativeMessagingHosts\com.umairdevus.pakgrab'
New-Item -Path $BraveKey -Force | Out-Null
Set-ItemProperty -Path $BraveKey -Name '(default)' -Value $RegValue
Write-Host "Registered for Brave: $BraveKey"

Write-Host 'Done. Restart your browser to apply.'
