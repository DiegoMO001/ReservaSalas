@echo off
setlocal
cd /d "%~dp0"
if not exist "dist\ReservaSalasSimplificada.jar" (
    echo Arquivo dist\ReservaSalasSimplificada.jar nao encontrado.
    echo Extraia o ZIP completo ou execute Clean and Build no NetBeans.
    pause
    exit /b 1
)
java -cp "dist\ReservaSalasSimplificada.jar;lib\*;dist\lib\*" servidor.ServidorMain
pause
