#!/bin/sh

APP_HOME="$(cd "$(dirname "$0")" && pwd)"
APP_BASE_NAME="$(basename "$0")"
DEFAULT_JVM_OPTS="-Xmx64m -Xms64m"

if [ -n "$JAVA_HOME" ]; then
    JAVACMD="$JAVA_HOME/bin/java"
else
    JAVACMD="$(command -v java)"
fi

if [ ! -x "$JAVACMD" ]; then
    echo "ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH." >&2
    echo "Please install Java 21 (JDK 21)." >&2
    exit 1
fi

WRAPPER_JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
if [ -f "$WRAPPER_JAR" ]; then
    exec "$JAVACMD" $DEFAULT_JVM_OPTS $JAVA_OPTS $GRADLE_OPTS "-Dorg.gradle.appname=$APP_BASE_NAME" -classpath "$WRAPPER_JAR" org.gradle.wrapper.GradleWrapperMain "$@"
fi

GRADLE_VERSION="9.2.1"
BOOTSTRAP_DIR="${HOME}/.gradle/wrapper/bootstrap"
BOOTSTRAP_HOME="${BOOTSTRAP_DIR}/gradle-${GRADLE_VERSION}"
BOOTSTRAP_GRADLE="${BOOTSTRAP_HOME}/bin/gradle"
ZIP_FILE="${BOOTSTRAP_DIR}/gradle-${GRADLE_VERSION}-bin.zip"
DIST_URL="https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip"

if [ ! -x "$BOOTSTRAP_GRADLE" ]; then
    mkdir -p "$BOOTSTRAP_DIR"
    echo "Downloading Gradle ${GRADLE_VERSION} from ${DIST_URL}..."
    curl -fL --retry 2 -o "$ZIP_FILE" "$DIST_URL" || exit 1
    echo "Extracting Gradle ${GRADLE_VERSION}..."
    unzip -q -o "$ZIP_FILE" -d "$BOOTSTRAP_DIR" || exit 1
    rm -f "$ZIP_FILE"
fi

exec "$BOOTSTRAP_GRADLE" "$@"
