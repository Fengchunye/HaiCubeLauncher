[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$AppImageDir,
    [Parameter(Mandatory = $true)][string]$Version,
    [Parameter(Mandatory = $true)][string]$OutputExe,
    [string]$IconPath = ""
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$repoRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$appImage = [IO.Path]::GetFullPath($AppImageDir)
$output = [IO.Path]::GetFullPath($OutputExe)
if ([string]::IsNullOrWhiteSpace($IconPath)) {
    $IconPath = Join-Path $repoRoot 'desktop\app\src\main\resources\branding\hcl.ico'
}
$icon = [IO.Path]::GetFullPath($IconPath)
$template = Join-Path $repoRoot 'desktop\single-exe\Program.cs'

foreach ($required in @($template, $icon, (Join-Path $appImage 'HaiCubeLauncher.exe'),
        (Join-Path $appImage 'app'), (Join-Path $appImage 'runtime'))) {
    if (-not (Test-Path -LiteralPath $required)) { throw "Required input not found: $required" }
}
if ($Version -notmatch '^[0-9A-Za-z._-]+$') { throw "Invalid version: $Version" }

$cscCandidates = @(
    'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe',
    'C:\Windows\Microsoft.NET\Framework\v4.0.30319\csc.exe'
)
$csc = $cscCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $csc) { throw 'The .NET Framework C# compiler (csc.exe) was not found.' }
$framework = Split-Path -Parent $csc
$assemblyVersion = (@(([regex]::Matches($Version, '\d+') | ForEach-Object { $_.Value }) + '0', '0', '0', '0'))[0..3] -join '.'

$tempRoot = Join-Path ([IO.Path]::GetTempPath()) ("hcl-single-exe-" + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tempRoot -Force | Out-Null
try {
    $payload = Join-Path $tempRoot 'payload.zip'
    [IO.Compression.ZipFile]::CreateFromDirectory(
        $appImage,
        $payload,
        [IO.Compression.CompressionLevel]::Optimal,
        $false
    )

    $sourcePath = Join-Path $tempRoot 'Program.cs'
    $source = (Get-Content -LiteralPath $template -Raw).Replace('__ENGINE_KEY__', $Version)
    [IO.File]::WriteAllText($sourcePath, $source, [Text.UTF8Encoding]::new($false))

    $assemblyPath = Join-Path $tempRoot 'AssemblyInfo.cs'
    $assembly = @"
using System.Reflection;

[assembly: AssemblyTitle("HaiCubeLauncher")]
[assembly: AssemblyDescription("HaiCubeLauncher single-file launcher")]
[assembly: AssemblyCompany("HaiCube")]
[assembly: AssemblyProduct("HaiCubeLauncher")]
[assembly: AssemblyCopyright("Copyright (C) HaiCube")]
[assembly: AssemblyVersion("$assemblyVersion")]
[assembly: AssemblyFileVersion("$assemblyVersion")]
[assembly: AssemblyInformationalVersion("$Version")]
"@
    [IO.File]::WriteAllText($assemblyPath, $assembly, [Text.UTF8Encoding]::new($false))

    $outputDir = Split-Path -Parent $output
    if ($outputDir) { New-Item -ItemType Directory -Path $outputDir -Force | Out-Null }
    $arguments = @(
        '/nologo',
        '/target:winexe',
        '/platform:x64',
        '/optimize+',
        '/debug-',
        "/win32icon:$icon",
        "/resource:$payload,hcl-payload.zip",
        "/out:$output",
        "/r:$framework\System.dll",
        "/r:$framework\System.Core.dll",
        "/r:$framework\System.Windows.Forms.dll",
        "/r:$framework\System.IO.Compression.dll",
        "/r:$framework\System.IO.Compression.FileSystem.dll",
        $sourcePath,
        $assemblyPath
    )
    & $csc @arguments
    if ($LASTEXITCODE -ne 0) { throw "csc failed with exit code $LASTEXITCODE" }
    if (-not (Test-Path -LiteralPath $output)) { throw "csc did not produce $output" }
    $item = Get-Item -LiteralPath $output
    Write-Output ("Built {0} ({1} bytes)" -f $item.FullName, $item.Length)
}
finally {
    Remove-Item -LiteralPath $tempRoot -Recurse -Force -ErrorAction SilentlyContinue
}
