@echo off
rem Runs all four algorithms under the same load and compares them.
rem Usage: run-demo.bat [steady|burst|ramp-up|ramp-down] [seconds]
cd /d "%~dp0"
set PROFILE=%1
set SECONDS=%2
if "%PROFILE%"=="" set PROFILE=burst
if "%SECONDS%"=="" set SECONDS=10
call mvn -q compile exec:java "-Dexec.args=demo %PROFILE% %SECONDS%"
pause
