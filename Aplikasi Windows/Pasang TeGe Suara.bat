@echo off
setlocal
cd /d "%~dp0"
title Pasang TeGe Suara
echo ============================================================
echo  PASANG TeGe Suara (cukup sekali)
echo  Butuh internet. Unduhan total +-4 GB, bisa 15-60 menit.
echo  Kalau terputus, klik dua kali file ini lagi: yang sudah
echo  terunduh tidak diulang.
echo ============================================================
echo.
set "UV_PYTHON_INSTALL_DIR=%~dp0alat\python"
set "UV_CACHE_DIR=%~dp0alat\cache"
set "HF_HOME=%~dp0data\hf"
set "HF_HUB_DISABLE_SYMLINKS_WARNING=1"
if not exist "alat" mkdir "alat"

if exist "alat\uv.exe" goto ADA_UV
echo [1/4] Mengunduh alat pemasang...
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; Invoke-WebRequest -Uri 'https://github.com/astral-sh/uv/releases/latest/download/uv-x86_64-pc-windows-msvc.zip' -OutFile 'alat\uv.zip'; Expand-Archive -Force 'alat\uv.zip' 'alat'; Remove-Item 'alat\uv.zip'"
if not exist "alat\uv.exe" goto GAGAL
:ADA_UV

echo [2/4] Menyiapkan Python...
if exist ".venv\Scripts\python.exe" goto ADA_PY
"alat\uv.exe" venv ".venv" --python 3.12
if errorlevel 1 goto GAGAL
:ADA_PY

echo [3/4] Memasang mesin suara (+-1 GB)...
"alat\uv.exe" pip install --python ".venv\Scripts\python.exe" --index-strategy unsafe-best-match --extra-index-url https://download.pytorch.org/whl/cpu "torch==2.11.0" "torchaudio==2.11.1" "omnivoice==0.2.1" "lameenc"
if errorlevel 1 goto GAGAL

echo [4/4] Mengunduh model suara (+-3 GB)...
".venv\Scripts\python.exe" -c "from huggingface_hub import snapshot_download; snapshot_download('k2-fsa/OmniVoice')"
if errorlevel 1 goto GAGAL

echo.
echo ============================================================
echo  SELESAI. Sekarang klik dua kali "Buka TeGe Suara".
echo ============================================================
pause
exit /b 0

:GAGAL
echo.
echo GAGAL. Periksa internet, lalu klik dua kali file ini lagi.
echo Bagian yang sudah terunduh tidak akan diulang.
pause
exit /b 1
