@echo off
rem Shares many question papers at once, from this computer.
title Stacq bulk upload
cd /d "%~dp0"
where java >nul 2>nul
if errorlevel 1 (
  echo Java is missing on this computer. Install "Microsoft OpenJDK 17" and try again.
  pause
  exit /b 1
)
java -Xmx2g -cp "bulk\*" desk.MainKt
if errorlevel 1 pause
