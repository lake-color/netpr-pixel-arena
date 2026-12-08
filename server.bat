@echo off
cd /d "%~dp0"
call "%~dp0gradlew.bat" -q jar || exit /b 1
java -cp build\libs\pixel-arena.jar pixelarena.server.GameServer %*
