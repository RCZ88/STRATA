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

rem ================================================================
rem  G7 GPU FIX: laptops with hybrid graphics (Intel iGPU + NVIDIA/
rem  AMD discrete) otherwise hand java.exe the POWER-SAVING adapter.
rem  IMPORTANT: the Windows "Graphics performance preference" value
rem  name must be the FULL PATH of the exe that opens the window -
rem  a bare "java.exe" entry is silently IGNORED by Windows (that is
rem  why the game kept running on the Intel iGPU).
rem  It is a per-user registry key (HKCU) - no admin rights needed.
rem ================================================================
set JAVAPATH=
for /f "delims=" %%i in ('where java') do (
  if not defined JAVAPATH set JAVAPATH=%%i
)
if not defined JAVAPATH set JAVAPATH=java.exe
set JAVAWPATH=%JAVAPATH:\java.exe=\javaw.exe%

echo  [GPU] Requesting the HIGH-PERFORMANCE adapter for:
 echo         %JAVAPATH%
reg add "HKCU\Software\Microsoft\DirectX\UserGpuPreferences" /v "%JAVAPATH%" /t REG_SZ /d "GpuPreference=2;" /f >nul 2>nul
reg add "HKCU\Software\Microsoft\DirectX\UserGpuPreferences" /v "%JAVAWPATH%" /t REG_SZ /d "GpuPreference=2;" /f >nul 2>nul
reg add "HKCU\Software\Microsoft\DirectX\UserGpuPreferences" /v "java.exe" /t REG_SZ /d "GpuPreference=2;" /f >nul 2>nul
reg add "HKCU\Software\Microsoft\DirectX\UserGpuPreferences" /v "javaw.exe" /t REG_SZ /d "GpuPreference=2;" /f >nul 2>nul
if errorlevel 1 (
  echo  [INFO] Could not set the GPU preference automatically.
  echo  If the game runs on the wrong GPU: Windows Settings ^> System ^> Display
  echo  ^> Graphics ^> add java.exe ^> High performance, or use the in-game
  echo  Settings ^> GRAPHICS ^> PREFERRED GPU + APPLY, then restart.
) else (
  echo  [GPU] High-performance GPU preference applied for the full java paths
  echo        ^(dedicated NVIDIA/AMD card on hybrid laptops^). Takes effect on THIS launch.
)

echo.
echo  Starting STRATA... (first boot compiles shaders, give it ~30 seconds)
echo.
"%JAVAPATH%" -Xmx3G -cp "build\classes;src\main\resources;lib\*" bf.Main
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
