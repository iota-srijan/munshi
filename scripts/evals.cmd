@echo off
rem Measures how often orders are read correctly. scripts\evals.cmd dev    or    scripts\evals.cmd test
rem Only one of the systems: scripts\evals.cmd dev munshi
call "%~dp0env.cmd"
chcp 65001 >nul
"%JAVA_HOME%\bin\java" -Dstdout.encoding=UTF-8 -jar target\munshi-0.1.0-SNAPSHOT.jar --spring.profiles.active=local,evals "--split=%1" "--only=%2"
