@echo off
echo ============================================
echo    Starting Java Server (Spring Boot)
echo ============================================
echo.

cd /d "%~dp0java-server"

echo Checking if Maven is available...
mvn --version >nul 2>&1
if %errorlevel% neq 0 (
    echo ERROR: Maven is not installed or not in PATH
    pause
    exit /b 1
)

echo Starting Spring Boot server...
echo Server will be available at: http://localhost:8080
echo API Documentation: http://localhost:8080/swagger-ui.html
echo.
echo Press Ctrl+C to stop the server.
echo.

mvn spring-boot:run

pause

