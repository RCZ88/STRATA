@echo off
title STRATA - playable build (self-healing launcher)
cd /d "%~dp0"
setlocal enabledelayedexpansion

set VERSION=STRATA-1.0.2
set STAMP=build\classes\.build-stamp
set CP=build\classes;src\main\resources;lib\*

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
rem  v5.7 SELF-HEALING BOOT: a partial copy-paste update can leave
rem  build\classes mixed (new + old + missing files), which is what
rem  caused "NoClassDefFoundError: bf/debug/StallWatchdog$QueueDepths".
rem  Before starting we check the build stamp, load+link every class
rem  (bf.debug.BootProbe), and if anything is off we REBUILD all
rem  classes from the shipped sources (needs javac / a JDK).
rem ================================================================
if "%~1"=="--rebuild" goto needrepair
if "%~1"=="--verify" goto verify
if "%~1"=="--atlas" goto atlas

set NEED=0
if not exist "%STAMP%" set NEED=1
if "%NEED%"=="0" for /f "usebackq delims=" %%v in ("%STAMP%") do if not "%%v"=="%VERSION%" set NEED=1
if "%NEED%"=="0" (
    java -cp "%CP%" bf.debug.BootProbe integrity >nul 2>nul
    if errorlevel 1 set NEED=1
)
if "%NEED%"=="1" goto needrepair
goto gpu

:verify
java -cp "%CP%" bf.debug.BootProbe verify packaging\manifest-sha256.txt
pause
exit /b 0

:atlas
java -cp "%CP%" bf.debug.BootProbe atlas atlas_dump.png
pause
exit /b 0

:needrepair
where javac >nul 2>nul
if errorlevel 1 goto norepair
echo [launcher] repairing the install: rebuilding every class from source (one-time)...
if exist build\classes rmdir /s /q build\classes
mkdir build\classes
dir /s /b src\main\java\*.java > build\.sources.txt
javac -encoding UTF-8 -d build/classes -cp "src/main/resources;lib/*" @build\.sources.txt
if errorlevel 1 (
    echo [ERROR] rebuild failed - your source files may be from two versions.
    echo         Re-extract the FULL zip over this folder and run again.
    pause
    exit /b 1
)
echo %VERSION% > "%STAMP%"
java -cp "%CP%" bf.debug.BootProbe integrity
if errorlevel 1 (
    echo [ERROR] classes still inconsistent after a clean rebuild.
    echo         Re-extract the FULL zip over this folder and run again.
    pause
    exit /b 1
)
echo [launcher] repair OK
goto gpu

rem ================================================================
rem  STRATA-1.0.1 LWJGL GUARDIAN: an unzip-over-install can leave OLD
rem  lwjgl jars next to the new ones - Windows then mixes versions and
rem  LWJGL prints "Incompatible Java and native library versions".
rem  BootProbe lwjglfix moves every foreign-version jar to lib\stale\.
rem ================================================================
java -cp "%CP%" bf.debug.BootProbe lwjglfix >nul 2>nul
java -cp "%CP%" bf.debug.BootProbe lwjgl    >nul 2>nul
if errorlevel 1 (
    echo [ERROR] lib\ holds inconsistent LWJGL jar versions that could not be repaired.
    echo         Delete every lwjgl*.jar in lib\ and re-extract the release zip over lib\.
    pause
    exit /b 1
)
goto gpu

:norepair
echo [WARN] javac not found (JRE-only install) - cannot auto-repair. Trying shipped classes...
java -cp "%CP%" bf.debug.BootProbe integrity
if errorlevel 1 (
    echo [ERROR] the shipped classes are inconsistent (partial copy-paste^) and javac
    echo         is not available. Fix ONE of these ways:
    echo           1^) install a JDK 21 from https://adoptium.net and run this again
    echo           2^) re-extract the complete zip over this folder
    pause
    exit /b 1
)
java -cp "%CP%" bf.debug.BootProbe lwjglfix >nul 2>nul
java -cp "%CP%" bf.debug.BootProbe lwjgl    >nul 2>nul
if errorlevel 1 (
    echo [ERROR] lib\ holds inconsistent LWJGL jar versions that could not be repaired.
    echo         Delete every lwjgl*.jar in lib\ and re-extract the release zip over lib\.
    pause
    exit /b 1
)
goto gpu

rem ================================================================
rem  G7 GPU FIX: laptops with hybrid graphics (Intel iGPU + NVIDIA/
rem  AMD discrete) otherwise hand java.exe the POWER-SAVING adapter.
rem  IMPORTANT: the Windows "Graphics performance preference" value
rem  name must be the FULL PATH of the exe that opens the window -
rem  a bare "java.exe" entry is silently IGNORED by Windows (that is
rem  why the game kept running on the Intel iGPU).
rem  It is a per-user registry key (HKCU) - no admin rights needed.
rem ================================================================
:gpu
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
"%JAVAPATH%" -Xmx3G -cp "%CP%" bf.Main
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
