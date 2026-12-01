@echo off
REM Starts the app WITH a console window, so you can see errors while testing.
cd /d "%~dp0"
java -jar tally-import-manager.jar
pause
