@echo off
REM Thin wrapper: forwards to deploy-tools\server.bat
cd /d "%~dp0..\deploy-tools"
call server.bat %*
exit /b %ERRORLEVEL%
