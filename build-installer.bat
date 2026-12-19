@echo off
rem =====================================================================
rem  StudyKeep - builds the Windows installer
rem  Needs: JDK 21 (java + jpackage), Maven, and WiX Toolset 3.14 for the
rem  .exe setup file. Without WiX it makes a portable .zip instead.
rem  Run it from this folder:   build-installer.bat
rem =====================================================================
setlocal EnableDelayedExpansion

set APP_NAME=StudyKeep
set APP_VERSION=1.0.0
set VENDOR=StudyKeep
set DESCRIPTION=Notes, checklists and deadline reminders for students
set MAIN_JAR=studykeep.jar
set MAIN_CLASS=com.studykeep.Launcher
set ICON=packaging\studykeep.ico
rem Made once for StudyKeep. Keep it the SAME for every later version, so a new installer replaces the old one.
set UPGRADE_ID=ee633026-fe18-4ed1-8a4c-28e8fe45c6e8

cd /d "%~dp0"

echo [1/4] Checking tools...
where java >nul 2>nul || (echo   Java not found. Install JDK 21 and add it to PATH. & exit /b 1)
where jpackage >nul 2>nul || (echo   jpackage not found. It comes with the JDK 21 ^(not a JRE^). & exit /b 1)
where mvn >nul 2>nul || (echo   Maven not found. Install Maven and add it to PATH. & exit /b 1)
findstr /C:"YOUR-PROJECT" /C:"YOUR-ANON-KEY" src\main\resources\supabase.properties >nul && (
    echo   supabase.properties still has the placeholder values.
    echo   Put your Supabase project URL and anon key in src\main\resources\supabase.properties.
    exit /b 1
)

echo [2/4] Building with Maven...
call mvn -q clean package
if errorlevel 1 (echo   Maven build failed. & exit /b 1)

rem Java modules the app needs (JavaFX, tray icon, HTTPS, Gson). jdk.crypto.ec only exists on some JDKs.
set MODULES=java.base,java.desktop,java.logging,java.naming,java.net.http,java.prefs,java.scripting,java.sql,java.xml,jdk.unsupported,jdk.charsets,jdk.localedata,jdk.zipfs
java --list-modules | findstr /B "jdk.crypto.ec@" >nul && set MODULES=!MODULES!,jdk.crypto.ec

if exist dist rmdir /s /q dist
set COMMON=--name %APP_NAME% --app-version %APP_VERSION% --vendor "%VENDOR%" --description "%DESCRIPTION%" --icon %ICON% --input target\app --main-jar %MAIN_JAR% --main-class %MAIN_CLASS% --dest dist --add-modules %MODULES% --jlink-options "--strip-debug --no-man-pages --no-header-files" --java-options "-Dfile.encoding=UTF-8"

where candle.exe >nul 2>nul && where light.exe >nul 2>nul
if errorlevel 1 goto portable

echo [3/4] WiX found: making the setup file...
jpackage --type exe %COMMON% --win-shortcut --win-menu --win-menu-group %APP_NAME% --win-dir-chooser --win-per-user-install --win-upgrade-uuid %UPGRADE_ID%
if errorlevel 1 (echo   jpackage failed. & exit /b 1)
echo [4/4] Done. Share this file:
dir /b dist\*.exe
echo   (Java is inside it. Students install nothing else.)
exit /b 0

:portable
echo [3/4] WiX 3.14 not found: making a portable zip instead...
jpackage --type app-image %COMMON%
if errorlevel 1 (echo   jpackage failed. & exit /b 1)
powershell -NoProfile -Command "Compress-Archive -Path 'dist\%APP_NAME%' -DestinationPath 'dist\%APP_NAME%-%APP_VERSION%-portable.zip' -Force"
echo [4/4] Done. Share dist\%APP_NAME%-%APP_VERSION%-portable.zip
echo   Unzip it and run %APP_NAME%\%APP_NAME%.exe. For a real setup file, install WiX 3.14 and run this again.
exit /b 0
