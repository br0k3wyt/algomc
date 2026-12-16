@echo off
setlocal EnableDelayedExpansion
title AlgoMC server
cd /d "%~dp0"

rem ---- Memory for the server. Raise MAX if you have RAM to spare (e.g. 6G).
set MIN_RAM=2G
set MAX_RAM=4G

rem ---- 1. Java 25 or newer is required for Minecraft 26.4
set JAVA=java
where java >nul 2>nul
if errorlevel 1 goto nojava
set JVER=
for /f "tokens=3" %%v in ('java -version 2^>^&1 ^| findstr /i "version" ^| findstr /v "Picked"') do set JVER=%%~v
for /f "tokens=1 delims=." %%m in ("!JVER!") do set JMAJOR=%%m
if "!JMAJOR!"=="" goto nojava
if !JMAJOR! LSS 25 goto oldjava
goto eula

:oldjava
echo.
echo Your Java is version !JVER!, but Minecraft 26.4 needs Java 25 or newer.
goto offerjava

:nojava
echo.
echo Java was not found.

:offerjava
echo.
echo Install "Eclipse Temurin 25 JDK" from https://adoptium.net/temurin/releases/?version=25
echo or let this script install it with winget now.
choice /c YN /m "Install Java 25 with winget now"
if errorlevel 2 goto end
winget install --id EclipseAdoptium.Temurin.25.JDK -e --accept-source-agreements --accept-package-agreements
echo.
echo Java installed. Close this window and run start.bat again so Windows picks up the new Java.
goto end

rem ---- 2. Minecraft EULA
:eula
if exist eula.txt (
  findstr /i "eula=true" eula.txt >nul && goto run
)
echo.
echo To run a Minecraft server you must accept the Minecraft EULA:
echo   https://aka.ms/MinecraftEULA
choice /c YN /m "Do you accept the Minecraft EULA"
if errorlevel 2 goto end
echo eula=true> eula.txt

rem ---- 3. Run. The first start downloads Minecraft and libraries (needs internet, takes a minute).
:run
echo.
echo Starting the server. Type "stop" here to shut it down safely.
echo Friends on your network join with the address shown by show-lan-address.bat
echo.
"%JAVA%" -Xms%MIN_RAM% -Xmx%MAX_RAM% -jar fabric-server-launch.jar nogui
echo.
echo The server has stopped.

:end
pause
