@echo off
REM ---------------------------------------------------------------------------
REM  Smart Parking - iFogSim : build and run all three placement strategies
REM
REM  Usage:   set IFOGSIM_HOME=C:\path\to\iFogSim
REM           scripts\run_all.bat [extra options, e.g. --zones 6 --slots 8]
REM ---------------------------------------------------------------------------
setlocal EnableDelayedExpansion

set "ROOT=%~dp0.."
if "%IFOGSIM_HOME%"=="" set "IFOGSIM_HOME=%ROOT%\..\iFogSim"

if not exist "%IFOGSIM_HOME%\src" (
  echo iFogSim not found at: %IFOGSIM_HOME%
  echo Set IFOGSIM_HOME to your iFogSim checkout ^(folder containing src and jars^).
  exit /b 1
)

set "BUILD=%ROOT%\build"
set "CP=%IFOGSIM_HOME%\jars\*"
if not exist "%BUILD%\classes" mkdir "%BUILD%\classes"

echo ==^> Compiling iFogSim + Smart Parking sources
if exist "%BUILD%\sources.txt" del "%BUILD%\sources.txt"
for /r "%IFOGSIM_HOME%\src" %%f in (*.java) do echo "%%f" >> "%BUILD%\sources.txt"
for /r "%ROOT%\src" %%f in (*.java) do echo "%%f" >> "%BUILD%\sources.txt"
REM javac argument files treat "\" as an escape, so switch to forward slashes
powershell -NoProfile -Command "(Get-Content '%BUILD%\sources.txt') -replace '\\','/' | Set-Content '%BUILD%\sources.txt'"
javac -nowarn -encoding UTF-8 -cp "%CP%" -d "%BUILD%\classes" @"%BUILD%\sources.txt"
if errorlevel 1 exit /b 1

cd /d "%ROOT%"
for %%M in (CLOUD FOG EDGEWARDS) do (
  echo.
  echo ==^> Running strategy: %%M
  java -cp "%BUILD%\classes;%CP%" org.fog.smartparking.SmartParkingSimulation --mode %%M %*
)

echo.
echo All strategies complete. Open results\dashboard.html in a browser.
endlocal
