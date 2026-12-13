$ErrorActionPreference = 'Stop'

$distribution = Split-Path -Parent $PSScriptRoot
$work = Join-Path ([System.IO.Path]::GetTempPath()) ("launcher-test-" + [guid]::NewGuid())
$failures = New-Object System.Collections.Generic.List[string]

function New-FakeInstallation([string] $installDir) {
    New-Item -ItemType Directory -Force -Path (Join-Path $installDir 'bin'), (Join-Path $installDir 'app') | Out-Null
    Copy-Item (Join-Path $distribution 'bin\dbeaver-mcp.cmd') (Join-Path $installDir 'bin')
    New-Item -ItemType Junction -Path (Join-Path $installDir 'runtime') -Target $env:JAVA_HOME | Out-Null
    Copy-Item (Join-Path $work 'quarkus-run.jar') (Join-Path $installDir 'app')
}

function Invoke-Launcher([string] $installDir, [string[]] $arguments) {
    $report = Join-Path $work 'report.txt'
    if (Test-Path $report) { Remove-Item $report }
    $env:LAUNCHER_TEST_REPORT = $report
    $stdout = Join-Path $work 'stdout.txt'
    $launcher = Join-Path $installDir 'bin\dbeaver-mcp.cmd'
    Push-Location ([System.IO.Path]::GetTempPath())
    try {
        $options = @{
            FilePath = $launcher
            NoNewWindow = $true
            Wait = $true
            PassThru = $true
            RedirectStandardOutput = $stdout
            RedirectStandardError = (Join-Path $work 'stderr.txt')
        }
        if ($arguments.Count -gt 0) {
            $options.ArgumentList = $arguments
        }
        $process = Start-Process @options
    } finally {
        Pop-Location
    }
    [pscustomobject]@{
        ExitCode = $process.ExitCode
        Stdout = [System.IO.File]::ReadAllText($stdout)
        Report = if (Test-Path $report) { [System.IO.File]::ReadAllLines($report, [System.Text.Encoding]::UTF8) } else { @() }
    }
}

function Assert-That([bool] $condition, [string] $message) {
    if (-not $condition) { $failures.Add($message) }
}

try {
    New-Item -ItemType Directory -Path $work | Out-Null
    & (Join-Path $env:JAVA_HOME 'bin\javac.exe') -d (Join-Path $work 'classes') (Join-Path $PSScriptRoot 'fake-app\LauncherReport.java')
    & (Join-Path $env:JAVA_HOME 'bin\jar.exe') --create --file (Join-Path $work 'quarkus-run.jar') --main-class LauncherReport -C (Join-Path $work 'classes') .

    $plain = Join-Path $work 'plain'
    New-FakeInstallation $plain
    $result = Invoke-Launcher $plain @('--first', 'second')
    Assert-That ($result.ExitCode -eq 0) "launcher exited with $($result.ExitCode)"
    Assert-That ($result.Report -contains "install-dir=$plain") "install-dir from another working directory was $($result.Report[0])"
    Assert-That ($result.Report -contains 'argument=--first' -and $result.Report -contains 'argument=second') 'plain arguments were not forwarded'
    Assert-That ($result.Stdout.Length -eq 0) "stdout was not empty: $($result.Stdout)"
    Assert-That ($result.Report -contains 'max-heap-size=268435456') "default max heap was $($result.Report -join ' | ')"

    $env:DBEAVER_MCP_JAVA_OPTS = '-Xmx512m'
    $override = Invoke-Launcher $plain @()
    Remove-Item Env:\DBEAVER_MCP_JAVA_OPTS
    Assert-That ($override.Report -contains 'max-heap-size=536870912') "DBEAVER_MCP_JAVA_OPTS did not override the max heap: $($override.Report -join ' | ')"

    $spaced = Invoke-Launcher $plain @('"--dbeavermcp.dbeaver.workspace-dir=C:\tmp\a b"')
    Assert-That ($spaced.Report -contains 'argument=--dbeavermcp.dbeaver.workspace-dir=C:\tmp\a b') "argument with a space arrived as $($spaced.Report -join ' | ')"

    $accented = Join-Path $work ("dbeaver mcp " + [string][char]0x00E7 + [char]0x00E3 + 'o')
    New-FakeInstallation $accented
    $result = Invoke-Launcher $accented @()
    Assert-That ($result.ExitCode -eq 0) "launcher in a folder with a space and an accent exited with $($result.ExitCode)"
    Assert-That ($result.Report -contains "install-dir=$accented") "install-dir with a space and an accent was $($result.Report -join ' | ')"
} finally {
    Remove-Item Env:\LAUNCHER_TEST_REPORT -ErrorAction SilentlyContinue
    Remove-Item Env:\DBEAVER_MCP_JAVA_OPTS -ErrorAction SilentlyContinue
    Get-ChildItem $work -Recurse -Attributes ReparsePoint -ErrorAction SilentlyContinue | ForEach-Object { $_.Delete() }
    Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
}

if ($failures.Count -gt 0) {
    $failures | ForEach-Object { Write-Output "FAIL: $_" }
    exit 1
}
Write-Output 'LAUNCHER TESTS OK'
