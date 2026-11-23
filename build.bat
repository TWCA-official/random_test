@echo off
rem Compiles the tool into .\out with the same JDK that check.bat uses
rem (JAVA_HOME, else JDK_PATH in check.bat, else the PATH).
rem Not needed before checking: check.bat compiles on every run.
call "%~dp0check.bat" /build
