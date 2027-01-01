@echo off
rem Opens the virtual phone in a window and installs the newest Stacq on it.
setlocal
set ADB=C:\Android\platform-tools\adb.exe
cd /d "%~dp0"
start "" C:\Android\emulator\emulator.exe -avd jannal -no-snapshot -gpu host
echo Starting the phone, about a minute...
%ADB% wait-for-device
:wait
for /f %%b in ('%ADB% shell getprop sys.boot_completed 2^>nul') do if "%%b"=="1" goto ready
ping -n 3 127.0.0.1 >nul
goto wait
:ready
for /f "delims=" %%f in ('dir /b /o-d Stacq-*.apk') do (
  set "APK=%%f"
  goto install
)
:install
%ADB% install -r "%APK%"
%ADB% shell cmd package compile -m speed -f com.stacq.ptu
%ADB% shell am start -n com.stacq.ptu/.MainActivity
