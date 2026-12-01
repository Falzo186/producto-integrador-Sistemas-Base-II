# Decisiones de diseño — JAVAES

Documentación de la tercera fase del compilador: **análisis semántico** y **acciones
semánticas de traducción** de JavaES a Java estándar.

Esta fase no optimiza, no genera código intermedio ni código de bajo nivel: JavaES y
Java son los dos lenguajes de alto nivel, así que la traducción es **directa y dirigida
por sintaxis** (cada regla de la gramática produce la construcción equivalente en Java).

---

## 1. Idea general

El compilador trabaja en fases y cada una depende de que la anterior haya terminado bien:

```
archivo .javaes
      │
      ▼  JavaESLexer  (ANTLR)            ──► tokens
      │
      ▼  JavaESParser (ANTLR)            ──► árbol sintáctico (ParseTree)
      │       si hubo errores: SE DETIENE (no existe derivación válida)
      ▼  Análisis semántico (3 recorridos) ──► tabla de símbolos + errores/advertencias
      │       si hubo errores: SE DETIENE (no se traduce un programa incorrecto)
      ▼  TraductorJava                   ──► archivos .java equivalentes
```

La regla de detenerse ya existía en el proyecto (`ParserRunner.mostrarArbol` no dibuja
el árbol si hubo errores) y aquí se mantiene: **el significado de un programa solo se
puede analizar si el programa está bien escrito**.

Dentro del análisis semántico ocurre lo contrario: **no se detiene en el primer error**.
Los tres recorridos se ejecutan siempre y al final se entrega la lista completa de
errores y advertencias, ordenada por línea y columna.

---

## 2. Clases del análisis semántico y la traducción

Las clases del análisis semántico y la traducción están en `src/semantico/`; la suite de pruebas, en `tests/`.

### Datos: qué sabe el compilador del programa

| Clase | Responsabilidad | Entradas | Salidas |
|---|---|---|---|
| `Tipo` | Representa un tipo de JavaES (`entero`, `decimal`, `cadena`, `booleano`, `caracter`, `vacio`, `nulo`, tipo-clase) más dos categorías internas: `DESCONOCIDO` (clase de Java que no podemos verificar) y `ERROR` (la expresión ya falló). Sabe si es numérico, si es asignable a otro tipo, cómo se promueve y cómo se llama en Java. | — | `esAsignableA`, `promover`, `enJava`, `valorPorDefectoEnJava` |
| `Simbolo` (+ `SimboloVariable`, `SimboloMetodo`, `SimboloClase`) | Una declaración del programa: nombre, tipo, modificadores, línea/columna donde se declaró, si se usó. `SimboloMetodo` guarda la firma completa (para la sobrecarga); `SimboloClase` guarda sus atributos y métodos. | datos de la declaración | consultas (`esFinal`, `esEstatico`, `firma`, …) |
| `Ambito` | Un nivel de la tabla de símbolos para variables. Los ámbitos se encadenan hacia el padre (`bloque → método → clase → global`) y buscar un nombre es subir por esa cadena: gana la declaración más cercana. | nombre a buscar | el `SimboloVariable`, o `null` |
| `TablaSimbolos` | Todo lo que el programa declara: clases, importaciones y la **clase envoltorio** que agrupa las variables y métodos globales. Resuelve un nombre de tipo (clase del programa → clase importada → `java.lang`). | nodo `tipo` o nombre | `Tipo` |
| `Atributos` | Los **atributos sintetizados** de una expresión: su tipo, su valor constante si se conoce al compilar, si es una variable (valor-L) y a qué símbolo se refiere. Es lo que cada regla de expresión "sube" a su padre. | — | `tipo`, `constante`, `esVariable`, `simbolo` |
| `ArbolDecorado` | Las anotaciones que el análisis deja colgadas de los nodos del árbol (el árbol no se modifica): valor constante de una expresión, símbolo al que se refiere cada nombre, y si el programa usa `leer()`. Evita recalcular lo mismo en los recorridos siguientes. | nodo | valor anotado |

### Apoyo

| Clase | Responsabilidad |
|---|---|
| `ReporteSemantico` | Equivalente de `ParserErrorListener` para esta fase. **Acumula** los diagnósticos (los recorridos no los descubren en orden de línea), **quita duplicados**, los **ordena** por línea/columna y los imprime en el mismo formato de cajas, separando ERRORES de ADVERTENCIAS con contadores propios. |
| `Constantes` | Evalúa expresiones constantes (JLS 15.29) y valida/traduce literales de texto. **No es plegado de constantes**: el valor solo se usa para verificar reglas que Java exige conocer al compilar (etiquetas de `caso`, `mientras(verdadero)`, constante que cabe en `caracter`, división entre cero). |
| `BibliotecaJava` | Lo que el analizador sabe de la biblioteca de Java: pregunta al JDK por reflexión si una clase existe y si es una excepción (en vez de mantener una lista a mano siempre incompleta), y tiene la tabla de métodos de `cadena` y de `Object` con su firma. |
| `ReglasDeclaracion` | Validaciones comunes a toda declaración: que el nombre también sea válido en Java (palabras reservadas de Java que en JavaES son identificadores normales) y que los modificadores sean coherentes según dónde aparecen. |
| `UtilArbol` | Preguntas sobre la **forma** de una expresión. La gramática codifica la precedencia con una regla por nivel, así que hasta `x` es una cadena de ~10 nodos; estas utilidades bajan por esa cadena para responder "¿esto es solo un nombre?", "¿es una instrucción válida?", "¿cuál de las dos expresiones del `para` es la condición?". |

### Los recorridos

| Clase | Responsabilidad | Entradas | Salidas |
|---|---|---|---|
| `RecolectorDeclaraciones` | **Recorrido 1.** Solo el primer nivel del árbol: registra clases, atributos, firmas de métodos, variables y métodos globales, `paquete` e `importar`. No entra a los cuerpos. | `ProgramaContext` | `TablaSimbolos` llena + errores del grupo A |
| `AnalizadorSemantico` | **Recorrido 2.** Visitor (`JavaESParserBaseVisitor<Atributos>`) sobre inicializadores y cuerpos: declara locales, resuelve cada nombre, calcula el tipo de cada expresión y verifica operadores, asignaciones, argumentos, condiciones y retornos. Decora el árbol. | árbol + tabla | errores de los grupos B y C |
| `AnalizadorFlujo` | **Recorrido 3.** Por dónde puede pasar la ejecución: código inalcanzable, `retornar` en todos los caminos y asignación definida (JLS cap. 16). Lleva un estado por punto del programa y lo une en cada bifurcación. | árbol decorado | errores del grupo D + advertencia W1 |
| `TraductorJava` | **Acciones semánticas de traducción.** Visitor con resultado `String`: cada nodo devuelve su código Java armado con el de sus hijos (atributo sintetizado `codigo`). Solo corre si no hubo errores. | árbol decorado + tabla | `Map<archivo.java, código>` |
| `SemanticRunner` | Orquesta el pipeline completo con el mismo patrón que `ParserRunner`, e imprime el resultado. | ruta del archivo | salida en consola + `Resultado` |
| `EjecutorJava` | Última etapa (opción 5): guarda los `.java` en `salida/<programa>/`, los compila con el JDK, muestra los errores de `javac` si los hay y ejecuta el programa en un proceso aparte, con límite de tiempo (10 s; 120 s si usa `leer()`) y de 500 líneas de salida. | ruta del archivo | archivos `.java`, `.class` y salida del programa |
| `PruebasSemanticas` | Batería automática (sin JUnit ni dependencias): compara los diagnósticos contra lo declarado en cada archivo de prueba, compila la traducción con `javac` y ejecuta los programas para comparar su salida. | carpetas de ejemplos | resumen + código de salida 0/1 |

---

## 3. Flujo de llamadas (para el diagrama de secuencia)

Secuencia real de la opción **4 (análisis completo)** del menú. Cada punto es una llamada:

1. `Main.main` lee la opción y la ruta del archivo → llama a `SemanticRunner.ejecutarCompleto(ruta)`.
2. `SemanticRunner` → `LexerRunner.ejecutarLexico(ruta)`: construye `JavaESLexer`, lo envuelve en
   `CommonTokenStream`, hace `tokens.fill()` e imprime la tabla de tokens y los errores léxicos.
3. `SemanticRunner` → `tieneErroresLexicos(texto)`: si hay algún token `ERROR_LEXICO` o
   `IDENTIFICADOR_INVALIDO`, **termina aquí**.
4. `SemanticRunner` → `ParserRunner.ejecutarParser(ruta)`: construye lexer → `CommonTokenStream` →
   `JavaESParser`, le instala `ParserErrorListener` y llama a `parser.programa()`.
   Durante esa llamada, cada error sintáctico dispara `ParserErrorListener.syntaxError()`,
   que imprime su caja; al volver, `ejecutarParser` imprime el resumen de la fase.
5. `SemanticRunner` → `analizarTexto(texto, false)`, que es el núcleo:
   1. `new JavaESLexer(...)` → `new CommonTokenStream(...)` → `new JavaESParser(...)`.
   2. `parser.programa()` → árbol sintáctico (`ProgramaContext`).
   3. `parser.getNumberOfSyntaxErrors()`: si es > 0, **termina aquí** (sin fase semántica).
   4. Crea `TablaSimbolos`, `ArbolDecorado` y `ReporteSemantico`.
   5. `new RecolectorDeclaraciones(...).recolectar(arbol)` → **recorrido 1**.
   6. `new AnalizadorSemantico(...).analizar(arbol)` → **recorrido 2**
      (visita inicializadores y luego cuerpos; cada `visitXxx` de expresión devuelve `Atributos`).
   7. `new AnalizadorFlujo(...).analizar(arbol)` → **recorrido 3**.
   8. Si `reporte.tieneErrores()` es falso: `TraductorJava.traducir(arbol, tabla, decorado)`
      → `Map<nombreArchivo, códigoJava>`. Si hay errores, la traducción queda en `null`.
6. `SemanticRunner.imprimirResultado(resultado)`:
   1. `reporte.imprimir()` → ordena, quita duplicados e imprime las cajas de errores y advertencias.
   2. Imprime el banner `ANÁLISIS SEMÁNTICO` y el resumen (sin errores / N errores y M advertencias).
   3. `SemanticRunner.ejecutarCompleto` no imprime la traducción por sí solo (`MOSTRAR_TRADUCCION = false`
      dentro de `SemanticRunner`); quien la muestra es `EjecutorJava`, en la opción 5.
7. Vuelve a `Main`, que muestra otra vez el menú.

La opción **5 (traducir, compilar y ejecutar)**:

1. `Main` → `EjecutorJava.traducirCompilarEjecutar(ruta)`.
2. `EjecutorJava` → `SemanticRunner.analizarTexto(texto, true)`; si hay errores se muestran y termina.
3. `guardar(...)` escribe los `.java` en `salida/<programa>/`; se imprime siempre el código generado.
4. `compilar(...)` usa `javax.tools.JavaCompiler`; si `javac` rechaza algo, muestra el mensaje y termina.
5. Si hay `principal()`, `ejecutar(...)` lanza otro proceso de Java y muestra su salida.

Las opciones **2 y 3** (ejemplos válidos e inválidos) ejecutan el análisis completo y, si el
programa no tiene errores, encadenan automáticamente la opción 5 (sin preguntar nada): por eso
al elegir un ejemplo válido se ve de corrido el análisis, la traducción, la compilación y la
ejecución.
sintácticos si los hay.

---

## 4. Qué detecta

**Errores** (bloquean la traducción), agrupados como en el catálogo del proyecto:

- **A. Declaraciones y ámbitos:** redeclaración de variable/atributo/global/parámetro/método/clase;
  local que oculta otra local o un parámetro; identificador o tipo no declarado; `vacio` como tipo de
  variable o parámetro; nombres que son palabras reservadas **de Java**; modificadores repetidos,
  contradictorios o no permitidos; literal fuera de rango; `paquete`/`importar` mal ubicados,
  repetidos, ambiguos o inexistentes.
- **B. Tipos y expresiones:** asignación o inicialización incompatible (con mensaje propio para la
  pérdida de precisión); cada operador con tipos inválidos; condición no booleana; valor-L inválido;
  reasignación de `final`; expresión que no es una instrucción válida; uso de `vacio` como valor;
  confundir método/variable/clase; `cambiar` (tipo, etiquetas constantes, compatibles y sin repetir);
  `capturar` (que sea una excepción, orden alcanzable, verificadas que nunca se lanzan).
- **C. Métodos, clases y miembros:** método no declarado; cantidad y tipo de argumentos; resolución de
  sobrecarga (ninguna aplicable o ambigua); miembro inexistente, o acceso sobre primitivo/`nulo`;
  acceso a miembro `privado` desde otra clase; uso de `este`/instancia en contexto estático;
  `este`/`super` fuera de clase; `nuevo` sobre clase inexistente o con argumentos.
- **D. Flujo:** `retornar` con/sin valor donde no corresponde y con tipo incompatible; falta `retornar`
  en algún camino; código inalcanzable; `romper`/`continuar` fuera de lugar; usos sin valor que no se
  pueden arreglar con un valor por defecto.

**Advertencias** (no bloquean, se cuentan aparte):

| | Qué avisa |
|---|---|
| W1 | Variable local que podría usarse sin haber sido inicializada *(el ejemplo de clase)* |
| W2 | Variable o parámetro declarado que nunca se usa |
| W3 | Comparar cadenas con `==` / `!=` (compara referencias; sugiere `.equals()`) |
| W4 | División o módulo entero entre cero constante |
| W5 | Variable asignada a sí misma |
| W6 | Atributo o método `privado` que nunca se usa |

### Cómo se evitan los errores en cascada

- Una expresión con error toma el tipo `ERROR`; cualquier operación sobre `ERROR` se acepta **en
  silencio**, porque el problema ya se reportó una vez.
- Los operadores de resultado fijo (`&&`, `==`, `<`, `!`) devuelven `booleano` aunque sus operandos
  estén mal, para no arrastrar el error hasta la condición que los contiene.
- Una declaración con error **igual registra su símbolo**, para que usarla después no produzca además
  "no declarado".
- Un tipo externo que no podemos verificar es `DESCONOCIDO` y nunca genera errores.
- El código inalcanzable se reporta una sola vez por bloque, no una por instrucción.

Comprobado: una expresión de 2000 operandos con un identificador inexistente produce **1** error, y
un programa con 200 errores independientes produce exactamente **200**.

---

## 5. Decisiones de criterio

Cada decisión está también comentada junto al código correspondiente.

| Tema | Decisión | Por qué |
|---|---|---|
| `decimal` | → `double` | El literal `9.5` de JavaES es un `double` en Java; con `float` no compilaría (haría falta `9.5f`). |
| `imprimir` | `imprimir(x)` → `System.out.println(x)`; acepta 0 o 1 argumento de cualquier tipo no `vacio`; retorna `vacio`. Se rechaza `imprimir(nulo)` literal | `System.out.println(null)` no compila: Java no sabe qué versión elegir. |
| `leer` | `leer()` → `JavaESRuntime.leer()`, que devuelve una línea de la entrada como `cadena` (`""` si se acabó) | Es el uso que le dan los ejemplos. La clase de apoyo se genera **solo** si el programa usa `leer()`. |
| Elementos globales | Se agrupan como miembros `static` de una clase generada `ProgramaGlobal`; desde otra clase se califican (`ProgramaGlobal.sumar(...)`) | Java no admite variables ni métodos fuera de una clase. Si un atributo, parámetro o local tapa a un global, **no** se califica (cambiaría el significado). |
| Archivos de salida | Un archivo `.java` por clase, más `ProgramaGlobal.java` y, si hace falta, `JavaESRuntime.java` | Java exige que una clase `public` esté en un archivo con su nombre, y un programa JavaES puede tener varias clases `publico`. |
| Punto de entrada | Si existe el método global `vacio principal()` sin parámetros, se genera el `main` de Java que lo llama. Sin él, el programa compila pero no se ejecuta | JavaES no tiene `main` propio; `principal` es la convención del proyecto. |
| Visibilidad | Solo `privado` restringe: se puede usar únicamente dentro de la clase que lo declara | Todas las clases generadas quedan en el mismo paquete, así que `publico`, `protegido` y sin modificador son accesibles entre ellas. |
| `super` | Equivale a `Object`: solo permite acceder a miembros de `Object` (`toString`, `equals`, `hashCode`, …) | JavaES no tiene herencia, así que la superclase de cualquier clase es `Object`. `super.metodoPropio()` no es válido en Java y se reporta. |
| `nuevo` | Para clases del programa solo `nuevo X()` sin argumentos | La gramática no permite declarar constructores: solo existe el constructor por defecto. |
| Ámbito de `caso` | Cada `caso` tiene su propio ámbito; el traductor encierra sus instrucciones entre llaves | En Java todo el `switch` comparte un ámbito. Las llaves conservan la regla de JavaES sin cambiar el comportamiento (`break` y la caída al caso siguiente funcionan igual). |
| Asignación definida | Es **advertencia**, y el traductor inicializa las locales sin valor con el valor por defecto de su tipo | Es el criterio visto en clase. Configurable con `AnalizadorFlujo.ASIGNACION_DEFINIDA_ES_ERROR`. No aplica a `final`: ahí el valor lo debe dar el programa una sola vez, así que es error. |
| `capturar` de excepciones verificadas | Solo se permiten si el cuerpo del `intentar` llama a código de Java que podría lanzarlas (`Exception` y `Throwable` siempre) | JavaES no tiene `lanzar`, así que en otro caso `javac` rechazaría el código generado. |
| Métodos que chocan con `Object` | Se exige que cumplan las reglas de Java para redefinir (`toString` → `publico` y `cadena`, etc.) | Al traducir redefinen el método heredado; si no cumplen, `javac` rechaza el resultado. |
| `paquete` repetido / `importar` tardío | Se reportan como error **aunque** el traductor podría normalizarlos | Son reglas de estructura de archivo de Java que el catálogo pide verificar; la alternativa es elegir o reordenar en silencio por el usuario. |
| Enteros con cero a la izquierda | `010` es **diez** y se traduce como `10` | En JavaES `[0-9]+` es decimal; en Java `010` sería octal (ocho). |

---

### Generación de código: por qué traducir a Java y no optimizar

La especificación permite generar código intermedio o interpretar; JavaES **traduce a Java** (transpilador):
ambos son lenguajes de alto nivel, así que cada construcción tiene una equivalente directa. No se genera
bytecode propio ni se optimiza: de eso se encarga `javac` y la máquina virtual de Java.

## 6. Limitaciones conocidas

- **Clases de bibliotecas que no son de Java.** De `java.*` y `javax.*` se verifica que la clase
  exista; de cualquier otra importación se acepta el nombre sin comprobar nada. Sus miembros nunca se
  verifican (tipo `DESCONOCIDO`), para no producir errores falsos.
- **Excepciones verificadas.** Como la gramática no tiene `lanzar`, no se puede saber qué excepciones
  lanza realmente una llamada a Java: basta con que el `intentar` llame a *algún* código externo para
  aceptar la captura.
- **Sobrecarga con tipos desconocidos.** Si un argumento es de tipo `DESCONOCIDO` y hay empate entre
  varias versiones, no se reporta ambigüedad y el tipo del resultado queda `DESCONOCIDO`.
- **`cadena`.** Se verifican los tipos de los métodos de la tabla conocida; de los demás métodos de
  `String` solo se comprueba, preguntando al JDK, que existan con esa cantidad de argumentos.
- **Asignación definida.** Es conservadora: ante una construcción que no puede decidir con certeza
  prefiere **no** avisar (cero avisos falsos) antes que arriesgarse a un aviso incorrecto.
- **Anidamiento extremo.** Un programa con decenas de miles de niveles de anidamiento agota la pila;
  el fallo está controlado y se informa ("demasiados niveles de anidamiento"), no se cae el programa.
- **Llamadas a Java.** Como no se verifican, un programa puede pasar el análisis semántico y ser
  rechazado por `javac` (método inexistente, tipo incompatible devuelto por una lista, excepción
  verificada sin capturar). La opción 5 (o la 2, que la invoca automáticamente) compila el
  resultado y muestra ese error, referido al
  archivo `.java` generado.
- **Validaciones imposibles sin tocar la gramática:** ninguna. No fue necesario modificar la gramática.
  Sí se agregó `-visitor` a la generación de ANTLR en `ejecutar.bat` (genera
  `JavaESParserVisitor`/`JavaESParserBaseVisitor`, que usan el analizador y el traductor).

---

## 7. Cómo ejecutar

Un único script compila (clases de ANTLR con `-visitor` incluidas) y ejecuta todo:

```batch
.\ejecutar.bat
```

```
1. Mostrar árbol sintáctico
2. Ejecutar ejemplo válido                -> analiza, traduce, compila y ejecuta sin preguntar
3. Ejecutar ejemplo con error              -> analiza y muestra los errores
4. Ejecutar análisis completo (léxico, sintáctico y semántico)
5. Traducir a Java, compilar y ejecutar
6. Salir
```

**Correr la batería de pruebas** (ya compilado, desde `producto-integrador`):

```batch
java -cp "build;antlr-4.13.2-complete.jar" PruebasSemanticas
```

Termina con código de salida 0 si todo pasa y 1 si algo falla. Verifica:

1. los 24 programas de `tests/semantica/valid/` no producen ningún error;
2. su traducción compila con `javac` sin un solo diagnóstico;
3. los que declaran `SALIDA_ESPERADA` se **ejecutan** y su salida coincide (prueba de que la
   traducción conserva el significado);
4. los 60 programas de `tests/semantica/invalid/` producen **exactamente** los
   diagnósticos declarados, en tipo, línea, columna y texto;
5. los 5 programas válidos y 5 inválidos del menú (`tests/valid` y `tests/invalid`):
   los válidos compilan y dan la salida esperada; los inválidos dan sus errores esperados;
6. casos extremos (programa vacío, solo comentarios, 200 errores seguidos, 150 `si` anidados,
   expresión de 2000 operandos, 20000 paréntesis).

Cada archivo de prueba declara en comentarios lo que espera:

```javaes
// ESPERADO: error linea=4 columna=12 mensaje contiene "ya fue declarada"
// ESPERADO: advertencia linea=7 columna=5 mensaje contiene "nunca se usa"
// SALIDA_ESPERADA: 42
// ENTRADA: texto que recibirá leer()
```
