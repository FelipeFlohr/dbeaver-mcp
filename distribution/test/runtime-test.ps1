param(
    [Parameter(Mandatory = $true)]
    [string] $Runtime
)

$ErrorActionPreference = 'Stop'

$expected = @(& (Join-Path (Split-Path -Parent $PSScriptRoot) 'runtime-modules.ps1'))
$present = & (Join-Path $Runtime 'bin\java.exe') --list-modules | ForEach-Object { ($_ -split '@')[0] }

$missing = $expected | Where-Object { $present -notcontains $_ }
if ($missing -or $expected.Count -eq 0) {
    $missing | ForEach-Object { Write-Output "MISSING: $_" }
    exit 1
}
Write-Output 'RUNTIME TESTS OK'
