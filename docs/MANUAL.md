# Manual de uso — JAVAES

## Requisitos

- Windows
- JDK 17 o superior, con `java` y `javac` en el PATH
- `antlr-4.13.2-complete.jar` (incluido)

## Compilación y ejecución

1. Abra PowerShell o CMD en la carpeta principal del repositorio o en `producto-integrador`.
2. Compile (genera las clases de ANTLR en `gen/` y compila todo en `build/`):

```powershell
.\compilar.bat
```

3. Ejecute el menú:

```powershell
.\ejecutar.bat
```

No ejecute `Main.java` directamente desde un IDE sin haber compilado: las clases de ANTLR deben generarse primero.

## Menú

| Opción | Qué hace |
|---|---|
| 1. Análisis léxico | Tabla de tokens con lexema, línea y columna; ofrece mostrar el árbol |
| 2. Análisis sintáctico | Valida la estructura y reporta los errores sintácticos |
| 3. Árbol sintáctico | Muestra el árbol de un programa sin errores |
| 4. Ejemplos válidos | Analiza un programa de `tests/valid` y ofrece ejecutarlo |
| 5. Ejemplos con error | Analiza un programa de `tests/invalid` |
| 6. Análisis semántico | Errores y advertencias semánticas |
| 7. Análisis completo | Las tres fases; se detiene en la primera con errores |
| 8. Traducir, compilar y ejecutar | Guarda los `.java` en `salida/`, los compila y ejecuta `principal()` |
| 9. Salir | Cierra el programa |

En las opciones 1, 2, 3, 6, 7 y 8 se escribe la ruta del archivo; `0` usa `tests/valid/01_calculadora.javaes`.

## Programas incluidos

**`tests/valid`**

- 01_calculadora: variables, operadores, métodos, `si` y `cambiar`
- 02_ciclos: `para`, `mientras`, `hacer`, `romper`, `continuar` y recursión
- 03_clases: clases, objetos, `este`, sobrecarga y miembros estáticos
- 04_excepciones: `intentar`, `capturar`, `finalmente`
- 05_entrada_datos: `leer()` (pide nombre y edad)
- 06_programa_completo: funciones, variables globales y locales y control de flujo anidado

**`tests/invalid`**

- 01_error_lexico
- 02_error_sintactico: falta de `;`, paréntesis sin cerrar y palabra reservada mal ubicada
- 03_error_semantico_tipos
- 04_error_semantico_ciclos
- 05_error_semantico_clases
- 06_errores_de_funciones: variable no declarada, argumentos incorrectos y asignación a función
- 07_errores_de_tipo: operaciones incompatibles y retorno de tipo incorrecto

**`tests/runtime`**: `division_entre_cero.javaes` (se usa con la opción 8).

**`examples`**: programas de ejemplo para la opción 8.

## Solución de problemas

| Problema | Solución |
|---|---|
| `javac` no se reconoce | Instale un JDK 17 o superior y agregue su carpeta `bin` al PATH |
| `UnsupportedClassVersionError` | El `java` del PATH es más antiguo que el `javac`: use la misma versión |
| Carpeta `build` no encontrada | Ejecute primero `compilar.bat` |
