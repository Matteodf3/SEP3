@echo off
echo ============================================
echo    Starting C# Shipment Microservice
echo ============================================
echo.

cd /d "%~dp0csharp-microservice\ShipmentService"

echo Checking if .NET SDK is available...
dotnet --version >nul 2>&1
if %errorlevel% neq 0 (
    echo ERROR: .NET SDK is not installed or not in PATH
    pause
    exit /b 1
)

echo Starting C# gRPC service...
echo Service will be available at: http://localhost:5001 (gRPC)
echo.
echo Press Ctrl+C to stop the service.
echo.

dotnet run

pause

