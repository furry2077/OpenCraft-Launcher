@echo off
title OpenCraft Launcher - Deploy to this PC
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0deploy.ps1"
if errorlevel 1 (
  echo.
  echo [x] Deploy failed. See messages above.
) else (
  echo.
  echo [ok] Deployed. Desktop shortcut: OpenCraft
)
pause
