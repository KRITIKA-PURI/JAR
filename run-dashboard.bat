@echo off
rem Opens the JavaFX dashboard. Requires JDK 17+ and Maven on PATH.
cd /d "%~dp0"
call mvn -q javafx:run
pause
