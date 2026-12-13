param(
    [Parameter(Mandatory = $true)]
    [string] $Output
)

$ErrorActionPreference = 'Stop'

$jlink = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\jlink.exe' } else { 'jlink' }
$modules = & (Join-Path $PSScriptRoot 'runtime-modules.ps1')

if (Test-Path -LiteralPath $Output) {
    Remove-Item -LiteralPath $Output -Recurse -Force
}
& $jlink --add-modules ($modules -join ',') --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output $Output
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}
