@echo off
title AlgoMC LAN address
echo.
echo Other computers on your home network can join this server at:
echo.
for /f "tokens=2 delims=:" %%a in ('ipconfig ^| findstr /c:"IPv4"') do (
  for /f "tokens=* delims= " %%b in ("%%a") do echo     %%b:25565
)
echo.
echo In Minecraft: Multiplayer ^> Add Server ^> type one of the addresses above.
echo It is usually the one starting with 192.168.
echo On this PC itself you can also use: localhost
echo.
pause
