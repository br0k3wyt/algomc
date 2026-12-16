@echo off
title AlgoMC firewall rule
rem Lets other computers on your PRIVATE (home) network reach the server on port 25565.
rem Right-click this file and choose "Run as administrator".
net session >nul 2>nul
if errorlevel 1 (
  echo Please right-click allow-firewall.bat and choose "Run as administrator".
  pause
  exit /b 1
)
netsh advfirewall firewall delete rule name="AlgoMC server" >nul 2>nul
netsh advfirewall firewall add rule name="AlgoMC server" dir=in action=allow protocol=TCP localport=25565 profile=private
echo.
echo Done. Computers on your home network can now connect on port 25565.
pause
