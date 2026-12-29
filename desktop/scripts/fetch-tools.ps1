# Downloads yt-dlp, FFmpeg/FFprobe and Deno for Windows into the desktop app's
# bundled tools folder before packaging. yt-dlp and Deno are verified with
# their published SHA-256 checksums; FFmpeg is checked by running it.
param(
    [string]$Destination = ""
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Root = Split-Path -Parent $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($Destination)) {
    $Destination = Join-Path $Root "resources\common\tools"
}
New-Item -ItemType Directory -Force -Path $Destination | Out-Null

$Tmp = Join-Path ([IO.Path]::GetTempPath()) ("pakgrab-tools-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $Tmp | Out-Null

function Get-RemoteFile {
    param([string]$Url, [string]$OutFile)
    Invoke-WebRequest -Uri $Url -OutFile $OutFile -UseBasicParsing -MaximumRedirection 10
}

function Get-Sha256 {
    param([string]$Path)
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

function Assert-Checksum {
    param([string]$File, [string]$Expected, [string]$Label)
    $actual = Get-Sha256 -Path $File
    if ($actual -ne $Expected.ToLowerInvariant()) {
        throw "$Label checksum mismatch (expected $Expected, got $actual)"
    }
}

try {
    Write-Host "Downloading tools for Windows into $Destination"

    # --- yt-dlp -----------------------------------------------------------
    $ytdlp = Join-Path $Tmp "yt-dlp.exe"
    $sums = Join-Path $Tmp "SHA2-256SUMS"
    Get-RemoteFile "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe" $ytdlp
    Get-RemoteFile "https://github.com/yt-dlp/yt-dlp/releases/latest/download/SHA2-256SUMS" $sums
    $expectedYtdlp = $null
    foreach ($line in Get-Content -LiteralPath $sums) {
        $parts = $line.Trim() -split "\s+", 2
        if ($parts.Count -eq 2 -and $parts[1].TrimStart("*") -eq "yt-dlp.exe") {
            $expectedYtdlp = $parts[0]
            break
        }
    }
    if (-not $expectedYtdlp) { throw "Could not find yt-dlp checksum for yt-dlp.exe" }
    Assert-Checksum -File $ytdlp -Expected $expectedYtdlp -Label "yt-dlp"
    Copy-Item -LiteralPath $ytdlp -Destination (Join-Path $Destination "yt-dlp.exe") -Force

    # --- FFmpeg / FFprobe -------------------------------------------------
    $ffmpegZip = Join-Path $Tmp "ffmpeg.zip"
    Get-RemoteFile "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-gpl.zip" $ffmpegZip
    $ffmpegDir = Join-Path $Tmp "ffmpeg"
    Expand-Archive -LiteralPath $ffmpegZip -DestinationPath $ffmpegDir -Force
    $ffmpegExe = Get-ChildItem -Path $ffmpegDir -Recurse -Filter "ffmpeg.exe" | Select-Object -First 1
    $ffprobeExe = Get-ChildItem -Path $ffmpegDir -Recurse -Filter "ffprobe.exe" | Select-Object -First 1
    if (-not $ffmpegExe -or -not $ffprobeExe) { throw "FFmpeg archive did not contain ffmpeg.exe and ffprobe.exe" }
    Copy-Item -LiteralPath $ffmpegExe.FullName -Destination (Join-Path $Destination "ffmpeg.exe") -Force
    Copy-Item -LiteralPath $ffprobeExe.FullName -Destination (Join-Path $Destination "ffprobe.exe") -Force

    # --- Deno -------------------------------------------------------------
    $denoZip = Join-Path $Tmp "deno.zip"
    $denoSumFile = Join-Path $Tmp "deno.sha256sum"
    Get-RemoteFile "https://github.com/denoland/deno/releases/latest/download/deno-x86_64-pc-windows-msvc.zip" $denoZip
    Get-RemoteFile "https://github.com/denoland/deno/releases/latest/download/deno-x86_64-pc-windows-msvc.zip.sha256sum" $denoSumFile
    $denoSumText = Get-Content -LiteralPath $denoSumFile -Raw
    $denoSumMatch = [regex]::Match($denoSumText, "[0-9a-fA-F]{64}")
    if (-not $denoSumMatch.Success) { throw "Could not read Deno checksum" }
    $expectedDeno = $denoSumMatch.Value
    Assert-Checksum -File $denoZip -Expected $expectedDeno -Label "Deno"
    $denoDir = Join-Path $Tmp "deno"
    Expand-Archive -LiteralPath $denoZip -DestinationPath $denoDir -Force
    $denoExe = Get-ChildItem -Path $denoDir -Recurse -Filter "deno.exe" | Select-Object -First 1
    if (-not $denoExe) { throw "Deno archive did not contain deno.exe" }
    Copy-Item -LiteralPath $denoExe.FullName -Destination (Join-Path $Destination "deno.exe") -Force

    # --- Sanity check -----------------------------------------------------
    & (Join-Path $Destination "yt-dlp.exe") --version
    if ($LASTEXITCODE -ne 0) { throw "yt-dlp.exe did not run" }
    $ffmpegVersion = & (Join-Path $Destination "ffmpeg.exe") -version
    if ($LASTEXITCODE -ne 0) { throw "ffmpeg.exe did not run" }
    $ffmpegVersion | Select-Object -First 1
    $denoVersion = & (Join-Path $Destination "deno.exe") --version
    if ($LASTEXITCODE -ne 0) { throw "deno.exe did not run" }
    $denoVersion | Select-Object -First 1

    Write-Host "Tools ready in $Destination"
} finally {
    Remove-Item -LiteralPath $Tmp -Recurse -Force -ErrorAction SilentlyContinue
}
