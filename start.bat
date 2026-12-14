@echo off
setlocal
cd /d "%~dp0"

where java >nul 2>nul
if errorlevel 1 (
    echo Java 21 is required. Install JDK/JRE 21 and make sure java is on PATH.
    pause
    exit /b 1
)

set "JAR="
for %%F in ("TextRPG-*.jar") do if exist "%%F" if not defined JAR set "JAR=%%F"
if not defined JAR for %%F in ("target\TextRPG-*.jar") do if exist "%%F" if not defined JAR set "JAR=%%F"

if not defined JAR (
    echo TextRPG-*.jar not found.
    echo In a source checkout run: mvnw.cmd package
    pause
    exit /b 1
)

java -jar "%JAR%" %*
if errorlevel 1 pause
