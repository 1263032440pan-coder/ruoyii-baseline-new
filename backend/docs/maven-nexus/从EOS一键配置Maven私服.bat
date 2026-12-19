@echo off
setlocal EnableExtensions
title Configure Maven Nexus HTTPS from EOS

rem Standalone bootstrap: downloads installer files from EOS, verifies SHA-256, then runs.
rem Optional: pass -SkipVerification to skip the final Maven dependency download check.
rem
rem EOS files:
rem   https://eos.ecso.jsxz-1.cmecloud.cn/docs/scripts/maven/Maven-settings-template.xml
rem   https://eos.ecso.jsxz-1.cmecloud.cn/docs/scripts/maven/Configure-Maven-Nexus-HTTPS.ps1

set "SKIP_VERIFY=0"
if /I "%~1"=="-SkipVerification" set "SKIP_VERIFY=1"
if /I "%~1"=="SkipVerification" set "SKIP_VERIFY=1"

powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -Command ^
  "$ErrorActionPreference='Stop'; $ProgressPreference='SilentlyContinue'; try { [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12 } catch {}; $baseUrl='https://eos.ecso.jsxz-1.cmecloud.cn/docs/scripts/maven'; $workDir=Join-Path $env:TEMP 'company-maven-nexus-setup'; New-Item -ItemType Directory -Force -Path $workDir | Out-Null; $files=@( @{ Name='Maven-settings-template.xml'; Sha256='c07ca822d18fc784f9fd9a70147d29a1b62a3896f1d1e071a0c881d8cbd317c6' }, @{ Name='Configure-Maven-Nexus-HTTPS.ps1'; Sha256='08c97ec5cd4921607f722343a6386d0d923cf12e23378f3ceca5a37f48ed4e96' } ); foreach ($item in $files) { $url=$baseUrl+'/'+$item.Name; $out=Join-Path $workDir $item.Name; Write-Host ('[download] '+$url); Invoke-WebRequest -Uri $url -OutFile $out -UseBasicParsing; if (-not (Test-Path -LiteralPath $out) -or ((Get-Item -LiteralPath $out).Length -le 0)) { throw ('download empty: '+$item.Name) }; $actual=(Get-FileHash -LiteralPath $out -Algorithm SHA256).Hash.ToLowerInvariant(); if ($actual -ne $item.Sha256) { throw ('SHA-256 mismatch for '+$item.Name+'. expected='+$item.Sha256+' actual='+$actual+'. Re-upload EOS files or update this BAT checksums.') }; Write-Host ('[ok] '+$item.Name+' sha256='+$actual) }; $installer=Join-Path $workDir 'Configure-Maven-Nexus-HTTPS.ps1'; Write-Host ('[run] '+$installer); if ('%SKIP_VERIFY%' -eq '1') { & $installer -SkipVerification; exit $LASTEXITCODE } else { & $installer; exit $LASTEXITCODE }"

set "EXIT_CODE=%ERRORLEVEL%"
echo.
if "%EXIT_CODE%"=="0" (
  echo [OK] Maven private repo configured from EOS.
  echo Settings: D:/env/maven/settings.xml
  echo Repository: D:/env/maven/company-repository
  echo Point IDE Maven user settings to D:/env/maven/settings.xml
  echo Or CLI: mvn -s D:/env/maven/settings.xml ...
) else (
  echo [FAIL] Configuration incomplete. See the error messages above.
)
echo.
pause
exit /b %EXIT_CODE%
