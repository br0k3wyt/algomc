@echo off
title Build AlgoMC mods
cd /d "%~dp0"
rem Rebuilds the AlgoMC mods from source and copies them into server\mods.
rem Needs Java 25 (the same one the server uses). The first build downloads Gradle and Minecraft, so it takes a few minutes.
call gradlew.bat build -x test
if errorlevel 1 (
  echo Build failed.
  pause
  exit /b 1
)
for %%m in (core order reinforcement globalnet combat worldrules banished shops) do (
  del /q "server\mods\algomc-%%m-*.jar" 2>nul
  copy /y "%%m\build\libs\algomc-%%m-*.jar" "server\mods\" >nul
)
echo.
echo Mods built and copied to server\mods. Restart the server to use them.
pause
