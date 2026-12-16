@echo off
setlocal
title OrzRepacker
cd /d "%~dp0"
"%~dp0jre\bin\java.exe" "-javaagent:%~dp0OrzRepacker.jar" -jar "%~dp0OrzRepacker.jar" %*
