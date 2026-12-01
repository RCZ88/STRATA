@echo off
rem Build StrataLauncher.exe with the MSVC x64 toolchain (Developer Command Prompt):
rem   cl /O2 /Fe:StrataLauncher.exe StrataLauncher.c /link /SUBSYSTEM:CONSOLE
rem or with MinGW-w64:
rem   gcc -O2 -municode -o StrataLauncher.exe StrataLauncher.c
echo Compiling StrataLauncher.exe (exports NvOptimusEnablement + AmdPowerXpressRequestHighPerformance)...
where cl >nul 2>nul
if not errorlevel 1 (
  cl /O2 /Fe:StrataLauncher.exe StrataLauncher.c /link /SUBSYSTEM:CONSOLE
  goto done
)
where gcc >nul 2>nul
if not errorlevel 1 (
  gcc -O2 -municode -o StrataLauncher.exe StrataLauncher.c
  goto done
)
echo Neither cl nor gcc found on PATH - run from an x64 Native Tools Command Prompt.
:done
