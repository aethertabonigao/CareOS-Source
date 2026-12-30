@echo off
setlocal
cd /d "%~dp0"
if not exist "target\careos-0.6.1.jar" (
  echo Build CareOS first with: mvn package
  exit /b 1
)
if defined JAVA_HOME (
  "%JAVA_HOME%\bin\java.exe" --module-path "target\javafx" --add-modules javafx.controls -cp "target\careos-0.6.1.jar;target\lib\*" com.careos.app.Launcher
) else (
  java --module-path "target\javafx" --add-modules javafx.controls -cp "target\careos-0.6.1.jar;target\lib\*" com.careos.app.Launcher
)
endlocal

