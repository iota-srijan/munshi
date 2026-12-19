@echo off
rem Compiles everything. Add "test" to run the tests as well.
call "%~dp0env.cmd"
if "%1"=="test" (call .\mvnw.cmd -B package) else (call .\mvnw.cmd -q -B package -DskipTests)
