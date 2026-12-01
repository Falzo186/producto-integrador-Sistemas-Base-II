@echo off
setlocal
cd /d "%~dp0"
set ANTLR_JAR=antlr-4.13.2-complete.jar
set "JAVA_EXE=%~dp0oracleJdk-26\bin\java.exe"
if not exist "%JAVA_EXE%" (
  set "JAVA_EXE=java"
)
if not exist %ANTLR_JAR% (
  echo No se encontro %ANTLR_JAR%. Descargue ANTLR4 y coloque el jar en la raiz del proyecto.
  pause
  exit /b 1
)

if not exist gen mkdir gen
if not exist build mkdir build

echo Generando clases ANTLR en gen\ ...
"%JAVA_EXE%" -jar %ANTLR_JAR% -Dlanguage=Java -o gen grammar\JavaESLexer.g4
if errorlevel 1 (
  echo Error al generar el lexer con ANTLR
  pause
  exit /b 1
)

REM Generar parser usando los tokens generados por el lexer
REM -visitor: genera JavaESParserVisitor/JavaESParserBaseVisitor, que usa el analizador semantico
"%JAVA_EXE%" -jar %ANTLR_JAR% -Dlanguage=Java -visitor -o gen -lib gen\grammar grammar\JavaESParser.g4

if errorlevel 1 (
  echo Error al generar el parser con ANTLR
  pause
  exit /b 1
)

echo Compilando fuentes Java...
REM Rutas relativas con comodines: funciona aunque la carpeta tenga espacios en su ruta
javac -encoding UTF-8 -cp %ANTLR_JAR% -d build gen\grammar\*.java src\lexer\*.java src\main\*.java src\parser\*.java src\semantico\*.java tests\*.java
set "JAVAC_EXIT=%errorlevel%"
if not "%JAVAC_EXIT%"=="0" (
  echo Error de compilacion
  pause
  exit /b 1
)

echo Compilacion completada. Clases en build\
pause
endlocal
