@echo off
rem Compileaza proiectul si creeaza planificator.jar (necesita JDK 21 sau mai nou).
cd /d "%~dp0"
if exist out rmdir /s /q out
javac --release 21 -encoding UTF-8 -d out src\planificator\*.java || exit /b 1
jar --create --file planificator.jar --main-class planificator.Main -C out . || exit /b 1
echo.
echo Gata: planificator.jar
