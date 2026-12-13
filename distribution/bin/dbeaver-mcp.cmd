@echo off
setlocal
for %%I in ("%~dp0..") do set "INSTALL_DIR=%%~fI"
"%INSTALL_DIR%\runtime\bin\java.exe" "-Ddbeavermcp.install-dir=%INSTALL_DIR%" -Xmx256m %DBEAVER_MCP_JAVA_OPTS% -jar "%INSTALL_DIR%\app\quarkus-run.jar" %*
exit /b %ERRORLEVEL%
