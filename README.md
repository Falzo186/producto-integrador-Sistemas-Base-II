# JAVAES — Compilador Completo (transpilador a Java)

Compilador educativo para **JavaES**, un lenguaje con sintaxis de Java y palabras clave en español.
Incluye análisis léxico, análisis sintáctico, análisis semántico, traducción a Java, y la compilación
y ejecución del programa traducido.

## Información del Curso

- **Materia:** Programación de Sistemas de Base 2
- **Institución:** Universidad Autónoma de Tamaulipas
- **Semestre:** 2026-2
- **Profesor:** Muñoz Quintero Dante Adolfo

## Integrantes

| Nombre | Matrícula |
|---|---|
| Jesus Alejandro Murillo Zavala | 2223330180 |
| Adela Vega Ruiz | 2223339021 |
| Clemente Pecina Jose Eduardo | 2193217022 |
| Saldaña Nieto Pedro Daniel | 2223330192 |

## Descripción del Lenguaje

JavaES es un lenguaje imperativo y orientado a objetos con tipos estáticos (`entero`, `decimal`,
`cadena`, `booleano`, `caracter`, `vacio`), funciones, clases, control de flujo (`si`, `mientras`,
`para`, `hacer`, `cambiar`) y manejo de excepciones (`intentar`, `capturar`, `finalmente`).
Extensión de los archivos: `.javaes`

**Ejemplo:**

```
entero factorial(entero n) {
    si (n <= 1) {
        retornar 1;
    } sino {
        retornar n * factorial(n - 1);
    }
}

vacio principal() {
    entero resultado = factorial(5);
    imprimir(resultado);
}
```

El método global `vacio principal()` es el punto de entrada del programa.

## Fases del Compilador

1. **Léxico** (ANTLR 4) — tokenización
2. **Sintáctico** (ANTLR 4) — árbol sintáctico y errores con recuperación
3. **Semántico** — tipos, alcance, tabla de símbolos y flujo
4. **Generación de código** — traducción a Java, compilación con `javac` y ejecución

![Arquitectura del compilador](docs/architecture.png)

## Cómo Ejecutar

### Requisitos

- Windows
- **JDK 17 o superior**, con `java` y `javac` disponibles en el PATH

```powershell
java -version
javac -version
```

### Compilar y ejecutar

Un único script hace todo: genera las clases de ANTLR, compila el proyecto y abre el menú.
Desde la raíz del repositorio (`producto-integrador-Sistemas-Base-II`):

```powershell
.\ejecutar.bat
```

### Menú

| Opción | Acción |
|---|---|
| 1 | Mostrar árbol sintáctico |
| 2 | Ejecutar ejemplo válido |
| 3 | Ejecutar ejemplo con error |
| 4 | Análisis completo (léxico, sintáctico y semántico) |
| 5 | Traducir a Java, compilar y ejecutar |
| 6 | Salir |

En las opciones 2 y 3 se elige un ejemplo de una lista: se muestra el análisis completo y, si el
programa es válido, se traduce, compila y ejecuta de inmediato, sin preguntar nada más.
En las opciones 1, 4 y 5 se escribe la ruta de un archivo, por ejemplo `tests/valid/01_calculadora.javaes`.

### Ejecutar la suite de pruebas automáticas (opcional)

```powershell
java -cp "build;antlr-4.13.2-complete.jar" PruebasSemanticas
```

(Requiere haber ejecutado antes `ejecutar.bat` al menos una vez, para que exista `build/`.)

## Estructura del Proyecto

```
producto-integrador/
├── README.md
├── LICENSE
├── ejecutar.bat          Único script: compila y ejecuta
├── antlr-4.13.2-complete.jar
├── src/                  Código fuente del compilador
│   ├── main/             Punto de entrada (menú)
│   ├── lexer/            Análisis léxico
│   ├── parser/           Análisis sintáctico y árbol
│   └── semantico/        Análisis semántico, traducción y ejecución
├── grammar/              Gramáticas ANTLR (JavaESLexer.g4, JavaESParser.g4)
├── gen/grammar/          Código generado por ANTLR
├── tests/
│   ├── valid/            Programas válidos
│   ├── invalid/          Programas con errores (léxicos, sintácticos, semánticos y de tipo)
│   ├── runtime/          Errores en tiempo de ejecución
│   ├── semantica/        Casos de la batería automática
│   ├── salidas/          Salidas del traductor (.txt y .java)
│   └── PruebasSemanticas.java   Suite de pruebas
├── docs/                 Entregable PDF, diagramas y decisiones de diseño
└── examples/             Programas de ejemplo
```

## Tokens Reconocidos

- **Tipos:** `entero`, `decimal`, `cadena`, `booleano`, `caracter`, `vacio`
- **Control:** `si`, `sino`, `mientras`, `para`, `hacer`, `cambiar`, `caso`, `defecto`, `romper`, `continuar`, `retornar`
- **Excepciones y clases:** `intentar`, `capturar`, `finalmente`, `lanzar`, `clase`, `interfaz`, `nuevo`, `este`, `super`
- **Modificadores:** `publico`, `privado`, `protegido`, `estatico`, `final`
- **Otros:** `verdadero`, `falso`, `nulo`, `importar`, `paquete`, `imprimir`, `leer`
- **Operadores:** `+ - * / % ++ -- == != < > <= >= && || ! = += -= *= /= %=`
- **Delimitadores:** `; , ( ) { } [ ] . :`
- **Literales:** enteros, decimales, cadenas, caracteres e identificadores

Catálogo completo en [docs/TOKENS.md](docs/TOKENS.md). Algunos tokens (`lanzar`, `interfaz`, los
corchetes) se reconocen en el léxico, pero la gramática actual no los usa.

## Reportes de Error

Cada error indica línea, columna y descripción:

```
+-----------------------------------------------------+
|           ERROR SEMANTICO #1
+-----------------------------------------------------+
| Linea:       8                                      |
| Columna:     16                                     |
+-----------------------------------------------------+
| Descripcion: el identificador 'y' no esta declarado
+-----------------------------------------------------+
```

Los errores en tiempo de ejecución (por ejemplo, división entre cero) los informa la máquina virtual de
Java y el menú indica que el programa terminó con error.

## Documentación Completa

- [docs/entregable_final.pdf](docs/entregable_final.pdf): especificación, arquitectura y demostración funcional
- [docs/design_decisions.md](docs/design_decisions.md): decisiones de diseño y limitaciones
- [docs/MANUAL.md](docs/MANUAL.md): manual de uso
