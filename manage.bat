@echo off
setlocal EnableExtensions EnableDelayedExpansion

set "WMS_ROOT=%~dp0"
set "WMS_ROOT=%WMS_ROOT:~0,-1%"
set "WMS_LOG_DIR=%WMS_ROOT%\logs"
set "WMS_BACKEND_JAR=%WMS_ROOT%\backend\target\wms-location-recommendation-demo.jar"
if not exist "%WMS_LOG_DIR%" mkdir "%WMS_LOG_DIR%"

:menu
cls
echo.
echo  WMS High-rack Inbound Location Demo V2
echo  ==================================
echo  1. Build project
echo  2. Start services
echo  3. Restart services
echo  4. Stop services
echo  5. Open page
echo  0. Exit
echo.
choice /c 123450 /n /m "Select an option:"
if errorlevel 6 goto :exit_menu
if errorlevel 5 goto :open_page
if errorlevel 4 goto :stop_services
if errorlevel 3 goto :restart_services
if errorlevel 2 goto :start_services
if errorlevel 1 goto :build_project
goto :menu

:build_project
echo.
echo [1/2] Install frontend dependencies and run typecheck/build...
pushd "%WMS_ROOT%\frontend"
if not exist "node_modules" (
  call npm install
  if errorlevel 1 (
    popd
    call :fail "Frontend dependency installation failed"
    goto :menu
  )
)
call npm run typecheck
if errorlevel 1 (
  popd
  call :fail "Frontend typecheck failed"
  goto :menu
)
call npm run build
if errorlevel 1 (
  popd
  call :fail "Frontend production build failed"
  goto :menu
)
popd

echo.
echo [2/2] Run backend tests and package...
call "%WMS_ROOT%\mvnw.cmd" -f "%WMS_ROOT%\backend\pom.xml" test package
if errorlevel 1 (
  call :fail "Backend tests or package failed"
  goto :menu
)
echo.
echo Build complete: %WMS_BACKEND_JAR%
pause
goto :menu

:start_services
echo.
if not exist "%WMS_BACKEND_JAR%" (
  echo Backend JAR not found. Please build the project first.
  pause
  goto :menu
)

where docker >nul 2>nul
if errorlevel 1 (
  call :fail "Docker CLI not found. Please install or start Docker Desktop"
  goto :menu
)

echo [1/4] Start MySQL container...
docker compose -f "%WMS_ROOT%\docker-compose.yml" up -d mysql
if errorlevel 1 (
  call :fail "MySQL container failed to start. Check Docker Desktop"
  goto :menu
)

echo [2/4] Wait for MySQL health check...
set "WMS_MYSQL_STATUS="
for /l %%N in (1,1,30) do (
  for /f "usebackq delims=" %%S in (`docker inspect --format "{{.State.Health.Status}}" wms-demo-mysql 2^>nul`) do set "WMS_MYSQL_STATUS=%%S"
  if "!WMS_MYSQL_STATUS!"=="healthy" goto :mysql_ready
  timeout /t 2 /nobreak >nul
)
call :fail "MySQL did not become healthy in time"
goto :menu

:mysql_ready
if not exist "%WMS_LOG_DIR%" mkdir "%WMS_LOG_DIR%"
call :managed_running backend "wms-location-recommendation-demo.jar"
if not errorlevel 1 (
  echo Backend service is already running. Skipping.
) else (
  echo [3/4] Start Spring Boot backend...
  powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$logDir='%WMS_LOG_DIR%'; $jar='%WMS_BACKEND_JAR%'; $p=Start-Process -FilePath 'java' -ArgumentList @('-jar',$jar) -WorkingDirectory '%WMS_ROOT%\backend' -RedirectStandardOutput (Join-Path $logDir 'backend.log') -RedirectStandardError (Join-Path $logDir 'backend-error.log') -PassThru; Set-Content -LiteralPath (Join-Path $logDir 'backend.pid') -Value $p.Id -Encoding ascii"
  if errorlevel 1 (
    call :fail "Backend process failed to start"
    goto :menu
  )
)

echo Wait for backend health endpoint...
set "WMS_BACKEND_READY=0"
for /l %%N in (1,1,30) do (
  powershell -NoProfile -ExecutionPolicy Bypass -Command "try { Invoke-WebRequest -UseBasicParsing -Uri 'http://127.0.0.1:8080/api/health' -TimeoutSec 2 | Out-Null; exit 0 } catch { exit 1 }" >nul 2>nul
  if not errorlevel 1 (
    set "WMS_BACKEND_READY=1"
    goto :backend_ready
  )
  timeout /t 2 /nobreak >nul
)
call :fail "Backend health endpoint did not respond. Check logs\backend-error.log"
goto :menu

:backend_ready
call :managed_running frontend "npm run dev"
if not errorlevel 1 (
  echo Frontend service is already running. Skipping.
) else (
  echo [4/4] Start Vite frontend...
  powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$logDir='%WMS_LOG_DIR%'; $p=Start-Process -FilePath 'cmd.exe' -ArgumentList @('/d','/c','npm run dev -- --host 0.0.0.0') -WorkingDirectory '%WMS_ROOT%\frontend' -RedirectStandardOutput (Join-Path $logDir 'frontend.log') -RedirectStandardError (Join-Path $logDir 'frontend-error.log') -PassThru; Set-Content -LiteralPath (Join-Path $logDir 'frontend.pid') -Value $p.Id -Encoding ascii"
  if errorlevel 1 (
    call :fail "Frontend process failed to start"
    goto :menu
  )
)
echo.
echo Services are running:
echo   Frontend http://localhost:5173
echo   Backend health http://localhost:8080/api/health
pause
goto :menu

:restart_services
echo.
call :stop_managed backend "wms-location-recommendation-demo.jar"
call :stop_managed frontend "npm run dev"
call :start_mysql_stop_only
echo Frontend and backend stopped. Starting again...
goto :start_services

:stop_services
echo.
call :stop_managed backend "wms-location-recommendation-demo.jar"
call :stop_managed frontend "npm run dev"
call :start_mysql_stop_only
echo Services stopped. The Docker data volume was kept.
pause
goto :menu

:start_mysql_stop_only
where docker >nul 2>nul
if errorlevel 1 exit /b 0
docker compose -f "%WMS_ROOT%\docker-compose.yml" stop mysql >nul 2>nul
exit /b 0

:open_page
start "" "http://localhost:5173"
goto :menu

:managed_running
if not exist "%WMS_LOG_DIR%\%~1.pid" exit /b 1
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "$pidText=Get-Content -LiteralPath '%WMS_LOG_DIR%\%~1.pid' -ErrorAction SilentlyContinue | Select-Object -First 1; if (-not $pidText) { exit 1 }; $targetId=0; if (-not [int]::TryParse($pidText,[ref]$targetId)) { exit 1 }; $process=Get-CimInstance Win32_Process -Filter ('ProcessId = ' + $targetId) -ErrorAction SilentlyContinue; if ($process -and $process.CommandLine -like ('*' + '%~2' + '*')) { exit 0 }; exit 1"
exit /b %ERRORLEVEL%

:stop_managed
if not exist "%WMS_LOG_DIR%\%~1.pid" exit /b 0
echo Stopping managed %~1 service...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "$pidFile='%WMS_LOG_DIR%\%~1.pid'; $expected='%~2'; $pidText=Get-Content -LiteralPath $pidFile -ErrorAction SilentlyContinue | Select-Object -First 1; $targetId=0; if ([int]::TryParse($pidText,[ref]$targetId)) { $process=Get-CimInstance Win32_Process -Filter ('ProcessId = ' + $targetId) -ErrorAction SilentlyContinue; if ($process -and $process.CommandLine -like ('*' + $expected + '*')) { $ids=[System.Collections.Generic.List[int]]::new(); function Add-Children([int]$parentId) { $children=Get-CimInstance Win32_Process -Filter ('ParentProcessId = ' + $parentId) -ErrorAction SilentlyContinue; foreach ($child in $children) { Add-Children ([int]$child.ProcessId); $ids.Add([int]$child.ProcessId) } }; Add-Children $targetId; $ids.Add($targetId); foreach ($id in ($ids | Sort-Object -Descending -Unique)) { Stop-Process -Id $id -Force -ErrorAction SilentlyContinue } } else { Write-Host 'PID file does not point to the expected managed process; skipping.' } }; Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue"
exit /b 0

:fail
echo.
echo [FAILED] %~1
pause
exit /b 1

:exit_menu
endlocal
exit /b 0
