#!/bin/sh
# Zekr launcher (macOS). Uses the Maven build output:
#   target/zekr.jar   application
#   target/lib/*      runtime dependencies, including SWT for this platform (copied by the build)
# Build first with:  mvn package -DskipTests
# SWT requires -XstartOnFirstThread on macOS.

DIR_NAME=$(cd "$(dirname "$0")" && pwd)
cd "$DIR_NAME" || exit 1

if [ -n "$JAVA_HOME" ]; then
	JAVA_CMD="$JAVA_HOME/bin/java"
else
	JAVA_CMD=java
fi

if [ ! -f target/zekr.jar ]; then
	echo "target/zekr.jar not found. Build Zekr first with: mvn package -DskipTests"
	exit 1
fi

MAIN_CLASS=net.sf.zekr.ZekrMain
CLASS_PATH="target/zekr.jar:target/lib/*"
VM_ARGS="-Xms64m -Xmx512m -XstartOnFirstThread -Djava.library.path=lib"

exec "$JAVA_CMD" $VM_ARGS -cp "$CLASS_PATH" $MAIN_CLASS "$@"
