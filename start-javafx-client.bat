@echo off
echo ============================================
echo    Starting JavaFX Client
echo ============================================
echo.

cd /d "%~dp0javafx-client"

echo Checking if Maven is available...
mvn --version >nul 2>&1
if %errorlevel% neq 0 (
    echo ERROR: Maven is not installed or not in PATH
    pause
    exit /b 1
)

echo Starting JavaFX client...
echo.
echo Make sure Java Server is running on http://localhost:8080
echo.
echo Press Ctrl+C to stop the client.
echo.

mvn javafx:run

pause

