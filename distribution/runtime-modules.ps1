$ErrorActionPreference = 'Stop'

$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
$patterns = Get-Content -Path (Join-Path $PSScriptRoot 'excluded-modules.txt') |
    ForEach-Object { ($_ -replace '#.*', '').Trim() } |
    Where-Object { $_ -ne '' } |
    ForEach-Object { '^' + [regex]::Escape($_).Replace('\*', '.*') + '$' }
& $java --list-modules |
    ForEach-Object { ($_ -split '@')[0] } |
    Where-Object { $module = $_; -not ($patterns | Where-Object { $module -match $_ }) }
