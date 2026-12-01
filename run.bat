@echo off
REM Starts the app WITHOUT a console window (use this for normal work and for auto-start).
REM Put this file in the same folder as tally-import-manager.jar.
cd /d "%~dp0"
start "" javaw -jar tally-import-manager.jar
