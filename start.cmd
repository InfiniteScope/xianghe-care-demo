@echo off
setlocal
cd /d "%~dp0"
chcp 65001 >nul
if not exist .local\users.properties (
  java -Dfile.encoding=UTF-8 tools\CreateDemo.java
  if errorlevel 1 goto failed
)
java -Dfile.encoding=UTF-8 tools\Start.java
if not errorlevel 1 exit /b 0
:failed
echo Check your JDK 17, database and configuration.
pause
exit /b 1
