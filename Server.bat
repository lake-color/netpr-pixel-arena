@echo off
cd /d "%~dp0"
call "%~dp0gradlew.bat" -q classes || exit /b 1
java -cp build\classes\java\main;build\resources\main arena.server.Server
pause
