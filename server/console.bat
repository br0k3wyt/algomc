@echo off
title AlgoMC console
cd /d "%~dp0"
rem Admin console for the running server. Start the server with start.bat first.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\console.ps1"
echo.
pause
