@echo off
where gradle >nul 2>nul
if errorlevel 1 (
  echo Gradle is not installed. Install Gradle 9.6 or run the GitHub Actions build.
  exit /b 1
)
gradle %*
