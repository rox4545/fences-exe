@echo off
cd /d "%~dp0"
javac -encoding UTF-8 -d out src\*.java || (pause & exit /b 1)
start "" http://localhost:8080
java -cp out Server
pause
