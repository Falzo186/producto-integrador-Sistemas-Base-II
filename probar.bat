@echo off
REM Ejecuta todas las pruebas automaticas (primero hay que compilar)
cd /d "%~dp0"
if not exist build (
  echo Ejecute compilar.bat primero.
  pause
  exit /b 1
)
java -cp "build;antlr-4.13.2-complete.jar" PruebasSemanticas
pause
