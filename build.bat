@echo off
title OpenCraft Launcher - Build
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build.ps1"
if errorlevel 1 (
  echo.
  echo [x] Build failed. See messages above.
) else (
  echo.
  echo [ok] Done. OpenCraftLauncher.jar / OpenCraft.exe
)
pause
