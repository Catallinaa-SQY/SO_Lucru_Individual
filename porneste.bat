@echo off
rem Porneste interfata grafica. Argumente optionale: --consola sau --test
cd /d "%~dp0"
if not exist planificator.jar call compileaza.bat || exit /b 1
if "%~1"=="" (
    start "" javaw -jar planificator.jar
) else (
    java -Dstdout.encoding=UTF-8 -jar planificator.jar %*
)
