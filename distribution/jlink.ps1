param(
    [Parameter(Mandatory = $true)]
    [string] $Output
)

$ErrorActionPreference = 'Stop'

$modules = Get-Content -Path (Join-Path $PSScriptRoot 'modules.txt') |
    ForEach-Object { ($_ -replace '#.*', '').Trim() } |
    Where-Object { $_ -ne '' }
$jlink = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\jlink.exe' } else { 'jlink' }

if (Test-Path -LiteralPath $Output) {
    Remove-Item -LiteralPath $Output -Recurse -Force
}
& $jlink --add-modules ($modules -join ',') --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output $Output
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}
