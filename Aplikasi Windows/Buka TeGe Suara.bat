@echo off
setlocal
cd /d "%~dp0"
title TeGe Suara - jangan tutup jendela ini selama dipakai
if exist ".venv\Scripts\python.exe" goto JALAN
echo TeGe Suara belum dipasang.
echo Klik dua kali "Pasang TeGe Suara" dulu.
pause
exit /b 1
:JALAN
set "HF_HOME=%~dp0data\hf"
set "HF_HUB_OFFLINE=1"
set "HF_HUB_DISABLE_SYMLINKS_WARNING=1"
set "PYTHONIOENCODING=utf-8"
".venv\Scripts\python.exe" "app\server.py"
pause
