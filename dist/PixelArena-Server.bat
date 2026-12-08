@echo off
cd /d "%~dp0"
java -cp pixel-arena.jar pixelarena.server.GameServer %*
pause
