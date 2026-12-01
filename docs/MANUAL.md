# Manual de uso — JAVAES

## Requisitos

- Windows
- JDK 17 o superior, con `java` y `javac` en el PATH
- `antlr-4.13.2-complete.jar` (incluido)

## Compilación y ejecución

Un único script hace todo: genera las clases de ANTLR, compila el proyecto y abre el menú.

1. Abra PowerShell o CMD dentro de la carpeta `producto-integrador`.
2. Ejecute:

```powershell
.\ejecutar.bat
```

La primera vez tarda unos segundos (genera y compila); si ya estaba compilado, vuelve a
compilar igual para garantizar que todo esté actualizado y luego abre el menú.

No ejecute `Main.java` directamente desde un IDE sin haber corrido `ejecutar.bat` antes: las
clases de ANTLR deben generarse primero.

## Menú

| Opción | Qué hace |
|---|---|
| 1. Mostrar árbol sintáctico | Muestra el árbol de un programa sin errores |
| 2. Ejecutar ejemplo válido | Elige un programa de `tests/valid`: lo analiza por completo y, si no tiene errores, lo traduce a Java, lo compila y lo ejecuta — todo de forma automática |
| 3. Ejecutar ejemplo con error | Elige un programa de `tests/invalid` y muestra sus errores |
| 4. Análisis completo | Léxico, sintáctico y semántico de un archivo cualquiera; se detiene en la primera fase con errores |
| 5. Traducir, compilar y ejecutar | Para un archivo cualquiera: guarda los `.java` en `salida/`, muestra el código generado, lo compila y ejecuta `principal()` |
| 6. Salir | Cierra el programa |

En las opciones 1, 4 y 5 se escribe la ruta del archivo; `0` usa `tests/valid/01_calculadora.javaes`.
En las opciones 2 y 3 se elige un número de una lista.

## Programas incluidos

**`tests/valid`** (5 programas)

- 01_calculadora: variables, operadores, métodos, `si` y `cambiar`
- 02_ciclos: `para`, `mientras`, `hacer`, `romper`, `continuar` y recursión
- 03_clases: clases, objetos, `este`, sobrecarga y miembros estáticos
- 04_excepciones: `intentar`, `capturar`, `finalmente`
- 05_entrada_datos: `leer()` (pide nombre y edad)

**`tests/invalid`** (5 programas)

- 01_error_lexico
- 02_error_sintactico: falta de `;`, paréntesis sin cerrar y palabra reservada mal ubicada
- 03_error_semantico_tipos
- 04_error_semantico_ciclos
- 05_error_semantico_clases

**`tests/runtime`**: `division_entre_cero.javaes` (se usa con la opción 5, de forma manual).

**`examples`**: programas de ejemplo adicionales para usar con la opción 5.

**`tests/semantica`**: los 24 válidos y 60 inválidos de la batería automática (`PruebasSemanticas`),
no se usan desde el menú.

## Solución de problemas

| Problema | Solución |
|---|---|
| `javac` no se reconoce | Instale un JDK 17 o superior y agregue su carpeta `bin` al PATH |
| `UnsupportedClassVersionError` | El `java` del PATH es más antiguo que el `javac`: use la misma versión |
| Error de compilación al ejecutar `ejecutar.bat` | Revise el mensaje de `javac`; suele deberse a un archivo editado a mano con un error de sintaxis Java |
