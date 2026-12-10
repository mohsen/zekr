@echo off
rem Zekr launcher (Windows). Uses the Maven build output:
rem   target\zekr.jar   application
rem   target\lib\*      runtime dependencies (copied by the build)
rem Build first with:  mvn package -DskipTests
setlocal
cd /d "%~dp0"

if defined JAVA_HOME (
	set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
) else (
	set "JAVA_CMD=java.exe"
)

if not exist "target\zekr.jar" (
	echo target\zekr.jar not found. Build Zekr first with: mvn package -DskipTests
	exit /b 1
)

set MAIN_CLASS=net.sf.zekr.ZekrMain
set "CLASS_PATH=target\zekr.jar;target\lib\*"
set VM_ARGS=-Xms64m -Xmx512m -Djava.library.path=lib

"%JAVA_CMD%" %VM_ARGS% -cp "%CLASS_PATH%" %MAIN_CLASS% %*

endlocal
