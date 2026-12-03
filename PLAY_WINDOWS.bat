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
rem  This writes the Windows "Graphics performance preference" for
rem  java.exe: GpuPreference=2 = high performance = your RTX/AMD card.
rem  It is a per-user registry key (HKCU) - no admin rights needed.
rem  You can undo it with Settings > Display > Graphics > java.exe.
rem ================================================================
reg add "HKCU\Software\Microsoft\DirectX\UserGpuPreferences" /v "java.exe" /t REG_SZ /d "GpuPreference=2;" /f >nul 2>nul
if errorlevel 1 (
  echo  [INFO] Could not set the GPU preference automatically.
  echo  If the game runs on the wrong GPU: Windows Settings ^> System ^> Display
echo  ^> Graphics ^> java.exe ^> High performance, or use the in-game
  echo  Settings ^> GRAPHICS ^> PREFERRED GPU + APPLY, then restart.
) else (
  echo  [GPU] High-performance GPU preference applied for java.exe (dedicated NVIDIA/AMD card on hybrid laptops).
)

rem ---- compile the latest sources (Gradle output, not the stale build\classes) ----
if exist gradlew.bat (
  echo  Building STRATA (incremental)...
  call gradlew.bat classes processResources -q
  if errorlevel 1 goto buildfail
)

echo.
echo  Starting STRATA... (first boot compiles shaders, give it ~30 seconds)
echo.
java -Xmx3G -cp "build\classes\java\main;build\resources\main;src\main\resources;lib\*" bf.Main
if errorlevel 1 (
  echo.
  echo  The game exited with an error. See crash.log in this folder.
  pause
)
exit /b 0

:buildfail
echo.
echo  [ERROR] The build failed. Run "gradlew.bat classes processResources"
echo  to see the compiler errors.
echo.
pause
exit /b 1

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
