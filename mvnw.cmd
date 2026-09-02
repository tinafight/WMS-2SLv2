@echo off
setlocal EnableExtensions

where mvn >nul 2>nul
if %ERRORLEVEL% EQU 0 (
  call mvn %*
  exit /b %ERRORLEVEL%
)

set "WMS_MAVEN_VERSION=3.9.9"
set "WMS_MAVEN_ROOT=%TEMP%\wms-demo-maven-%WMS_MAVEN_VERSION%"
if exist "%WMS_MAVEN_ROOT%\bin\mvn.cmd" goto use_local_maven

where powershell >nul 2>nul
if %ERRORLEVEL% EQU 0 (
  echo Maven not found. Preparing Maven %WMS_MAVEN_VERSION% in the user temp directory...
  powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference='Stop'; $mavenRoot='%WMS_MAVEN_ROOT%'; $archive=Join-Path $env:TEMP 'apache-maven-%WMS_MAVEN_VERSION%-bin.zip'; $extract=Join-Path $env:TEMP 'wms-demo-maven-extract'; if (-not (Test-Path -LiteralPath $archive)) { Invoke-WebRequest -UseBasicParsing -Uri 'https://archive.apache.org/dist/maven/maven-3/%WMS_MAVEN_VERSION%/binaries/apache-maven-%WMS_MAVEN_VERSION%-bin.zip' -OutFile $archive }; if (Test-Path -LiteralPath $extract) { Remove-Item -LiteralPath $extract -Recurse -Force }; Expand-Archive -LiteralPath $archive -DestinationPath $extract -Force; $source=Join-Path $extract 'apache-maven-%WMS_MAVEN_VERSION%'; if (Test-Path -LiteralPath $mavenRoot) { Remove-Item -LiteralPath $mavenRoot -Recurse -Force }; Move-Item -LiteralPath $source -Destination $mavenRoot"
  if exist "%WMS_MAVEN_ROOT%\bin\mvn.cmd" goto use_local_maven
)

where docker >nul 2>nul
if not %ERRORLEVEL% EQU 0 (
  echo Maven is not installed and neither a local Maven cache nor Docker was found.
  echo Install Java 17 and Docker Desktop, or install Maven separately.
  exit /b 1
)

set "WMS_ROOT=%~dp0"
set "WMS_ROOT=%WMS_ROOT:~0,-1%"
docker run --rm -v "%WMS_ROOT%:/workspace" -w /workspace maven:3.9-eclipse-temurin-17 mvn %*
exit /b %ERRORLEVEL%

:use_local_maven
call "%WMS_MAVEN_ROOT%\bin\mvn.cmd" %*
exit /b %ERRORLEVEL%
