@echo off
chcp 65001 >nul
title Xuejitai - launcher
cd /d "%~dp0"

set JRE=jre\bin\java.exe
if not exist "%JRE%" set JRE=java

rem ---- verify the bundled runtime before launching a detached process ----
"%JRE%" -version >nul 2>&1
if not errorlevel 1 goto runtime_ready

rem A damaged/incompatible bundled JRE can fail without leaving a useful server log.
rem Fall back to an installed Java runtime when one is available.
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" (
  set "JRE=%JAVA_HOME%\bin\java.exe"
  "%JAVA_HOME%\bin\java.exe" -version >nul 2>&1
  if not errorlevel 1 goto runtime_ready
)
set "JRE=java"
java -version >nul 2>&1
if errorlevel 1 (
  echo [ERROR] The bundled Java runtime could not start, and no working Java was found on PATH.
  echo   Please re-extract the complete package, including its jre folder, or install Java 8 or later.
  pause
  exit /b 1
)

:runtime_ready
if not exist app.jar (
  echo [ERROR] app.jar is missing. Please unzip the whole package again.
  pause
  exit /b 1
)

set PORT=8090

rem ---- is our app already running on 8090? ----
powershell -NoProfile -Command "try{ $r=Invoke-WebRequest -UseBasicParsing http://localhost:8090/api/health -TimeoutSec 2; if($r.Content -match 'xuejitai-backend'){exit 0}else{exit 1} }catch{ exit 1 }"
if not errorlevel 1 (
  set PORT=8090
  goto open
)

rem ---- use 8091 if our dedicated port is already occupied ----
netstat -ano | findstr ":8090 " | findstr LISTENING >nul
if not errorlevel 1 set PORT=8091

echo.
echo   Starting Xuejitai on port %PORT% ...
echo.

start "Xuejitai server (close this window to stop)" /min "%JRE%" -Dfile.encoding=UTF-8 -jar app.jar --server.port=%PORT%

echo   Waiting for the server to be ready (first run creates the database) ...
powershell -NoProfile -Command "$ok=$false; for($i=0;$i -lt 180;$i++){ try{ $r=Invoke-WebRequest -UseBasicParsing http://localhost:%PORT%/api/health -TimeoutSec 1; if($r.StatusCode -eq 200){$ok=$true;break} }catch{}; Start-Sleep -Milliseconds 500 }; if($ok){exit 0}else{exit 1}"
if errorlevel 1 (
  echo.
  echo [ERROR] Server did not start within 90 seconds.
  echo   1^) Make sure the folder path has no special characters if possible.
  echo   2^) See the log in the minimized window for details.
  pause
  exit /b 1
)

:open
echo   Opening browser ...
start "" "http://localhost:%PORT%"

echo.
echo   ================================================================
echo    System    : http://localhost:%PORT%
echo    Accounts  : teacher T0012 / 123456
echo                student 20230101 / 123456
echo    Stop      : close the minimized "Xuejitai server" window
echo   ================================================================
echo.
echo   You can close this window now.
ping -n 6 127.0.0.1 >nul
