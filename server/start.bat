@echo off
setlocal
title AlgoMC server
cd /d "%~dp0"

rem ---- Memory for the server. Raise MAX if you have RAM to spare (e.g. 6G).
set MIN_RAM=2G
set MAX_RAM=4G

rem ---- 1. Java 25 or newer is required for Minecraft 26.4
rem Prefer an installed Temurin 25+ even if an older Java comes first on PATH.
set JAVA=java
for /d %%d in ("%ProgramFiles%\Eclipse Adoptium\jdk-25*" "%ProgramFiles%\Eclipse Adoptium\jdk-26*" "%ProgramFiles%\Eclipse Adoptium\jdk-27*") do (
  if exist "%%~d\bin\java.exe" set "JAVA=%%~d\bin\java.exe"
)
if not "%JAVA%"=="java" goto checkjava
where java >nul 2>nul
if errorlevel 1 goto nojava

:checkjava
"%JAVA%" -version 2> "%TEMP%\algomc-java-version.txt"
findstr /r /c:"version \"2[5-9]" /c:"version \"[3-9][0-9]" "%TEMP%\algomc-java-version.txt" >nul
if errorlevel 1 goto oldjava
goto eula

:oldjava
echo.
echo This Java is too old. Minecraft 26.4 needs Java 25 or newer. You have:
type "%TEMP%\algomc-java-version.txt"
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
rem Turn on the local admin console (console.bat) with a random password.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\setup-rcon.ps1"
echo.
echo Starting the server. Type "stop" here to shut it down safely.
echo Friends on your network join with the address shown by show-lan-address.bat
echo To type commands from a separate window, run console.bat
echo.
"%JAVA%" -Xms%MIN_RAM% -Xmx%MAX_RAM% -jar fabric-server-launch.jar nogui
echo.
echo The server has stopped.

:end
pause
