@echo off
echo ============================================
echo    Rebuilding All Services
echo ============================================
echo.

echo [1/3] Rebuilding Java Server...
cd /d "%~dp0java-server"
call mvn clean install -DskipTests
if %errorlevel% neq 0 (
    echo ERROR: Failed to build Java Server
    pause
    exit /b 1
)
echo       Java Server built successfully.

echo.
echo [2/3] Rebuilding C# Microservice...
cd /d "%~dp0csharp-microservice\ShipmentService"
call dotnet clean
call dotnet build
if %errorlevel% neq 0 (
    echo ERROR: Failed to build C# Microservice
    pause
    exit /b 1
)
echo       C# Microservice built successfully.

echo.
echo [3/3] Rebuilding JavaFX Client...
cd /d "%~dp0javafx-client"
call mvn clean install -DskipTests
if %errorlevel% neq 0 (
    echo ERROR: Failed to build JavaFX Client
    pause
    exit /b 1
)
echo       JavaFX Client built successfully.

echo.
echo ============================================
echo All services rebuilt successfully!
echo ============================================
echo.
pause

