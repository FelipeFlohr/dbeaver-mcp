param(
    [Parameter(Mandatory = $true)]
    [string] $Version,
    [Parameter(Mandatory = $true)]
    [string] $System,
    [Parameter(Mandatory = $true)]
    [string] $Architecture
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$root = Split-Path -Parent $PSScriptRoot
$dist = Join-Path $root 'target\dist'
$tree = Join-Path $dist 'dbeaver-mcp'
$archive = Join-Path $dist "dbeaver-mcp-$Version-$System-$Architecture.zip"

foreach ($path in @($tree, $archive)) {
    if (Test-Path -LiteralPath $path) {
        Remove-Item -LiteralPath $path -Recurse -Force
    }
}
foreach ($folder in @('bin', 'app', 'databases')) {
    New-Item -ItemType Directory -Force -Path (Join-Path $tree $folder) | Out-Null
}
Copy-Item (Join-Path $PSScriptRoot 'bin\dbeaver-mcp'), (Join-Path $PSScriptRoot 'bin\dbeaver-mcp.cmd') (Join-Path $tree 'bin')
& (Join-Path $PSScriptRoot 'jlink.ps1') -Output (Join-Path $tree 'runtime')
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}
Copy-Item (Join-Path $root 'dbeaver-mcp\target\quarkus-app\*') (Join-Path $tree 'app') -Recurse
Copy-Item (Join-Path $PSScriptRoot 'databases\README.md') (Join-Path $tree 'databases')
Copy-Item (Join-Path $root 'examples') (Join-Path $tree 'examples') -Recurse
Copy-Item (Join-Path $root 'LICENSE'), (Join-Path $root 'README.md') $tree

$zip = [System.IO.Compression.ZipFile]::Open($archive, [System.IO.Compression.ZipArchiveMode]::Create)
try {
    Get-ChildItem -LiteralPath $tree -Recurse -File | ForEach-Object {
        $entryName = 'dbeaver-mcp/' + $_.FullName.Substring($tree.Length + 1).Replace('\', '/')
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, $entryName, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    }
} finally {
    $zip.Dispose()
}
Write-Output $archive
