@echo off
echo ============================================
echo    SEP3 Database Setup
echo ============================================
echo.

echo This will create and seed the databases.
echo PostgreSQL password will be required.
echo Default password: 1
echo.

set PGPASSWORD=1
set PGPORT=5433

echo.
echo [1/6] Checking PostgreSQL connection on port %PGPORT%...
psql -U postgres -p %PGPORT% -c "SELECT version();" >nul 2>&1
if %errorlevel% neq 0 (
    echo       ERROR: Cannot connect to PostgreSQL on port %PGPORT%
    echo       Please ensure PostgreSQL is running on port %PGPORT%
    pause
    exit /b 1
)
echo       PostgreSQL connection OK.

echo [2/6] Dropping existing databases (if they exist)...
psql -U postgres -p %PGPORT% -c "DROP DATABASE IF EXISTS warehouse_db;" >nul 2>&1
psql -U postgres -p %PGPORT% -c "DROP DATABASE IF EXISTS shipment_db;" >nul 2>&1
echo       Existing databases dropped.

echo [3/6] Creating warehouse_db database...
psql -U postgres -p %PGPORT% -c "CREATE DATABASE warehouse_db;" >nul 2>&1
if %errorlevel% equ 0 (
    echo       Database warehouse_db created successfully.
) else (
    echo       ERROR: Failed to create warehouse_db database.
    pause
    exit /b 1
)

echo [4/6] Creating shipment_db database...
psql -U postgres -p %PGPORT% -c "CREATE DATABASE shipment_db;" >nul 2>&1
if %errorlevel% equ 0 (
    echo       Database shipment_db created successfully.
) else (
    echo       ERROR: Failed to create shipment_db database.
    pause
    exit /b 1
)

echo [5/6] Running schema.sql...
psql -U postgres -p %PGPORT% -d warehouse_db -f "%~dp0database\schema.sql"
if %errorlevel% neq 0 (
    echo       ERROR: Failed to run schema.sql
    pause
    exit /b 1
)
echo       Schema applied successfully.

echo [6/6] Running seed.sql...
psql -U postgres -p %PGPORT% -d warehouse_db -f "%~dp0database\seed.sql"
if %errorlevel% neq 0 (
    echo       WARNING: Some seed data may have failed (duplicates are OK).
) else (
    echo       Seed data inserted successfully.
)

echo.
echo ============================================
echo Database setup complete!
echo ============================================
echo.
echo Default users created (all use password: password123):
echo   - admin        (ADMIN role)
echo   - supervisor1  (SUPERVISOR role)
echo   - supervisor2  (SUPERVISOR role)
echo   - operator1    (WAREHOUSE_OPERATOR role)
echo   - operator2    (WAREHOUSE_OPERATOR role)
echo   - operator3    (WAREHOUSE_OPERATOR role)
echo   - customer1    (CUSTOMER role)
echo   - customer2    (CUSTOMER role)
echo   - customer3    (CUSTOMER role)
echo.
echo Database: warehouse_db on port %PGPORT%
echo.
pause


