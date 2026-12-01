@echo off
REM Compila (si hace falta) y ejecuta JavaES. Es el UNICO script necesario:
REM genera las clases de ANTLR, compila todo el codigo fuente y abre el menu.
setlocal
cd /d "%~dp0"

set "ANTLR_JAR=antlr-4.13.2-complete.jar"
if not exist "%ANTLR_JAR%" (
  echo Error: no se encontro %ANTLR_JAR% en esta carpeta.
  pause
  exit /b 1
)

where javac >nul 2>nul
if errorlevel 1 (
  echo Error: no se encontro "javac". Instale un JDK 17 o superior y agreguelo al PATH.
  pause
  exit /b 1
)

if not exist gen mkdir gen
if not exist build mkdir build

echo Generando clases ANTLR...
java -jar "%ANTLR_JAR%" -Dlanguage=Java -o gen grammar\JavaESLexer.g4
if errorlevel 1 (
  echo Error al generar el lexer con ANTLR
  pause
  exit /b 1
)

REM -visitor: genera JavaESParserVisitor/JavaESParserBaseVisitor, que usa el
REM analizador semantico y el traductor a Java.
java -jar "%ANTLR_JAR%" -Dlanguage=Java -visitor -o gen -lib gen\grammar grammar\JavaESParser.g4
if errorlevel 1 (
  echo Error al generar el parser con ANTLR
  pause
  exit /b 1
)

echo Compilando fuentes Java...
javac -encoding UTF-8 -cp "%ANTLR_JAR%" -d build gen\grammar\*.java src\lexer\*.java src\main\*.java src\parser\*.java src\semantico\*.java tests\*.java
if errorlevel 1 (
  echo Error de compilacion
  pause
  exit /b 1
)

echo Iniciando JAVAES...
echo.
java -cp "build;%ANTLR_JAR%" Main

pause
endlocal
