@echo off
rem Zekr launcher for development (Windows). Runs compiled classes directly:
rem   target\classes    application classes and resources
rem   target\lib\*      runtime dependencies (copied by the build)
rem Build first with:  mvn compile
setlocal
cd /d "%~dp0"

if defined JAVA_HOME (
	set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
) else (
	set "JAVA_CMD=java.exe"
)

if not exist "target\classes\net\sf\zekr\ZekrMain.class" (
	echo Compiled classes not found. Build Zekr first with: mvn compile
	exit /b 1
)

set MAIN_CLASS=net.sf.zekr.ZekrMain
set "CLASS_PATH=target\classes;target\lib\*"
set VM_ARGS=-Xms64m -Xmx512m -Djava.library.path=lib

"%JAVA_CMD%" %VM_ARGS% -cp "%CLASS_PATH%" %MAIN_CLASS% %*

endlocal
