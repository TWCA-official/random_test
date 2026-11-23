@echo off
rem ===========================================================================
rem check.bat - randomness self-check for a 'String genRandom()' method
rem
rem Usage: check.bat path\to\File.java [N] [options]
rem   N = minimum number of random bits each value must carry (default 64)
rem   The report is printed and saved to reports\<File>-report.txt
rem
rem Requires JDK 17 or later (a JRE is not enough). The JDK is taken from:
rem   1. the JAVA_HOME environment variable, if it is set
rem   2. otherwise JDK_PATH below; edit that line to use a specific JDK, e.g.
rem        set "JDK_PATH=C:\Program Files\Java\jdk-21"
rem   3. otherwise java and javac on the PATH
rem
rem The tool is compiled into .\out on every run, so it is always up to date
rem (for example after git pull).
rem ===========================================================================
setlocal
set "JDK_PATH="

if "%~1"=="" goto usage

rem ---- locate the JDK ------------------------------------------------------
set "JHOME="
set "JSRC=PATH"
if defined JAVA_HOME (
  set "JHOME=%JAVA_HOME%"
  set "JSRC=JAVA_HOME environment variable"
) else if defined JDK_PATH (
  set "JHOME=%JDK_PATH%"
  set "JSRC=JDK_PATH in check.bat"
)
if defined JHOME (
  set "JAVA=%JHOME%\bin\java.exe"
  set "JAVAC=%JHOME%\bin\javac.exe"
) else (
  set "JAVA=java"
  set "JAVAC=javac"
)
if defined JHOME if not exist "%JAVAC%" goto nojdk
if not defined JHOME (where javac >nul 2>&1 || goto nojdk)

rem ---- check the version (javac prints e.g. "javac 21.0.3" or "javac 1.8.0_402")
set "JV="
for /f "tokens=2" %%v in ('call "%JAVAC%" -version 2^>^&1 ^| findstr /b /c:"javac "') do set "JV=%%v"
if not defined JV goto nojdk
for /f "delims=." %%m in ("%JV%") do set "JMAJOR=%%m"
if %JMAJOR% LSS 17 goto oldjdk

rem ---- compile the tool ----------------------------------------------------
pushd "%~dp0"
if not exist out mkdir out
"%JAVAC%" -encoding UTF-8 -nowarn -d out src\rndtest\*.java
set "RC=%ERRORLEVEL%"
popd
if not "%RC%"=="0" (
  echo Error: the tool could not be compiled with JDK %JV%.
  exit /b 2
)
if /i "%~1"=="/build" (
  echo Build OK with JDK %JV% ^(%JSRC%^).
  exit /b 0
)

rem ---- run -----------------------------------------------------------------
"%JAVA%" -cp "%~dp0out" rndtest.Main check %*
exit /b %ERRORLEVEL%

:usage
echo Usage: check.bat path\to\File.java [N, default 64] [--classpath extra.jar] [--format dec^|hex^|base64] [--lang zh]
echo Example: check.bat test_case\test_secure_random.java
exit /b 2

:nojdk
echo Error: no JDK found ^(looked in: %JSRC%^).
if defined JHOME echo   %JHOME%\bin\javac.exe does not exist.
echo   This tool needs JDK 17 or later; a JRE is not enough.
echo   Install a JDK, then set the JAVA_HOME environment variable, or set JDK_PATH
echo   at the top of check.bat, or add the JDK's bin folder to the PATH.
exit /b 2

:oldjdk
echo Error: JDK %JV% found ^(%JSRC%^), but JDK 17 or later is required.
echo   Set JAVA_HOME, or JDK_PATH at the top of check.bat, to a JDK 17 or later.
exit /b 2
