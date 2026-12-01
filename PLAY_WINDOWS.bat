@echo off
title STRATA - playable build
cd /d "%~dp0"

rem ---- find java ----
where java >nul 2>nul
if errorlevel 1 goto nojava

rem ---- make sure it is Java 21 or newer ----
for /f "tokens=3" %%v in ('java -version 2^>^&1 ^| findstr /i version') do set JV=%%v
set JV=%JV:"=%
echo Found Java %JV%
java -version 2>&1 | findstr /C:"version 21" /C:"version 22" /C:"version 23" /C:"version 24" /C:"version 25" >nul
if errorlevel 1 goto oldjava

echo.
echo  Starting STRATA... (first boot compiles shaders, give it ~30 seconds)
echo.
java -Xmx3G -cp "build\classes;src\main\resources;lib\*" bf.Main
if errorlevel 1 (
  echo.
  echo  The game exited with an error. See crash.log in this folder.
  pause
)
exit /b 0

:nojava
echo.
echo  [ERROR] Java was not found on this PC.
echo  Install Java 21 (Adoptium Temurin JRE/JDK):
echo      https://adoptium.net/temurin/releases/?version=21
echo  Then run PLAY_WINDOWS.bat again.
echo.
pause
exit /b 1

:oldjava
echo.
echo  [WARN] STRATA needs Java 21 or newer (you have %JV%).
echo  Install it from https://adoptium.net/temurin/releases/?version=21
echo  and make sure "java -version" reports 21 or higher, then retry.
echo.
pause
exit /b 1
