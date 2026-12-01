@echo off
chcp 65001 >nul
call "%~dp0find-java.bat"
if not defined JAVA_HOME (
  echo [LOI] Khong tim thay JDK 17+. Hay cai JDK hoac dat bien JAVA_HOME.
  exit /b 1
)
cd /d "%~dp0"
call mvnw.cmd -q -DskipTests compile
if errorlevel 1 exit /b 1
"%JAVA_HOME%\bin\java.exe" -cp target\classes com.library.server.storage.DemoDataSeeder data-demo
if errorlevel 1 exit /b 1
echo [OK] Da tao du lieu demo tai thu muc data-demo
exit /b 0
