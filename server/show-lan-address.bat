@echo off
title AlgoMC LAN address
echo.
echo Other computers on your home network can join this server.
echo Look for the "IPv4 Address" lines below (usually the one starting with 192.168.):
echo.
ipconfig > "%TEMP%\algomc-ipconfig.txt"
findstr /c:"IPv4" "%TEMP%\algomc-ipconfig.txt"
echo.
echo In Minecraft on the other computer: Multiplayer, Add Server, and type that number,
echo for example 192.168.1.20 (port 25565 is the default, so you can leave it off).
echo On this PC itself you can use: localhost
echo.
pause
