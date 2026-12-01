@echo off
REM Builds the runnable JAR: target\tally-import-manager.jar
REM Needs JDK 21 (JAVA_HOME set) and Maven (or use the Maven button in VS Code).
cd /d "%~dp0"
mvn clean package
if errorlevel 1 (
    echo.
    echo BUILD FAILED. Check the messages above.
) else (
    echo.
    echo BUILD OK:  target\tally-import-manager.jar
)
pause
