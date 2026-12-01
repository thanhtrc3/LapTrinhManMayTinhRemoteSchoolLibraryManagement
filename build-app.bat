@echo off
chcp 65001 >nul
call "%~dp0find-java.bat"
if not defined JAVA_HOME (
  echo [LOI] Khong tim thay JDK 17+. Hay cai JDK hoac dat bien JAVA_HOME.
  exit /b 1
)
cd /d "%~dp0"
echo [1/4] Dang bien dich du an bang Maven...
call mvnw.cmd -q -DskipTests package
if errorlevel 1 (
  echo [LOI] Bien dich Maven that bai.
  exit /b 1
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\package-windows-app.ps1" -JavaHome "%JAVA_HOME%" -ProjectRoot "%~dp0."
if errorlevel 1 (
  echo [LOI] Dong goi app that bai.
  exit /b 1
)
exit /b 0
