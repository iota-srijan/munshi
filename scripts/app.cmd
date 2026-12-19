@echo off
rem Starts the shop on http://localhost:8080 with its own database and the pretend WhatsApp.
call "%~dp0env.cmd"
"%JAVA_HOME%\bin\java" -jar target\munshi-0.1.0-SNAPSHOT.jar --spring.profiles.active=local %*
