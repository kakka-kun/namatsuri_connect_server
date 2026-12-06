@rem
@rem Gradle startup script for Windows (with official Gradle 9.2.1 bootstrap)
@rem

@if "%DEBUG%"=="" @echo off
if "%OS%"=="Windows_NT" setlocal
if defined SystemRoot set "PATH=%PATH%;%SystemRoot%\System32;%SystemRoot%\WindowsPowerShell\v1.0"

set DIRNAME=%~dp0
if "%DIRNAME%"=="" set DIRNAME=.
set APP_BASE_NAME=%~n0
set APP_HOME=%DIRNAME%

set DEFAULT_JVM_OPTS="-Xmx64m" "-Xms64m"

@rem Find java.exe
if defined JAVA_HOME goto findJavaFromJavaHome

set JAVA_EXE=java.exe
%JAVA_EXE% -version >NUL 2>&1
if %ERRORLEVEL% equ 0 goto execute

echo.
echo ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH.
echo Please install Java 21 (JDK 21) and set JAVA_HOME or add it to PATH.
echo.
goto fail

:findJavaFromJavaHome
set JAVA_HOME=%JAVA_HOME:"=%
set JAVA_EXE=%JAVA_HOME%\bin\java.exe

if exist "%JAVA_EXE%" goto execute

echo.
echo ERROR: JAVA_HOME is set to an invalid directory: %JAVA_HOME%
echo Please set JAVA_HOME to your JDK 21 installation directory.
echo.
goto fail

:execute
set WRAPPER_JAR=%APP_HOME%gradle\wrapper\gradle-wrapper.jar
if exist "%WRAPPER_JAR%" (
    "%JAVA_EXE%" %DEFAULT_JVM_OPTS% %JAVA_OPTS% %GRADLE_OPTS% "-Dorg.gradle.appname=%APP_BASE_NAME%" -classpath "%WRAPPER_JAR%" org.gradle.wrapper.GradleWrapperMain %*
    goto end
)

set GRADLE_VERSION=9.2.1
set BOOTSTRAP_DIR=%USERPROFILE%\.gradle\wrapper\bootstrap
set BOOTSTRAP_HOME=%BOOTSTRAP_DIR%\gradle-%GRADLE_VERSION%
set BOOTSTRAP_GRADLE=%BOOTSTRAP_HOME%\bin\gradle.bat
set ZIP_FILE=%BOOTSTRAP_DIR%\gradle-%GRADLE_VERSION%-bin.zip
set DIST_URL=https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip

if not exist "%BOOTSTRAP_GRADLE%" (
    if not exist "%BOOTSTRAP_DIR%" mkdir "%BOOTSTRAP_DIR%"
    echo Bootstrapping Gradle %GRADLE_VERSION% via Java...
    "%JAVA_EXE%" "%APP_HOME%gradle\wrapper\BootstrapGradle.java" "%DIST_URL%" "%BOOTSTRAP_DIR%"
    if not exist "%BOOTSTRAP_GRADLE%" (
        echo.
        echo ERROR: Failed to bootstrap Gradle %GRADLE_VERSION%.
        echo Please ensure Java 17 or Java 21 is installed and you have internet access.
        echo.
        goto fail
    )
)

call "%BOOTSTRAP_GRADLE%" %*

:end
if %ERRORLEVEL% equ 0 goto mainEnd

:fail
set EXIT_CODE=%ERRORLEVEL%
if %EXIT_CODE% equ 0 set EXIT_CODE=1
if not ""=="%GRADLE_EXIT_CONSOLE%" exit %EXIT_CODE%
exit /b %EXIT_CODE%

:mainEnd
if "%OS%"=="Windows_NT" endlocal

:omega
