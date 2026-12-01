import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

// ----------------------------------------------------------------------
// PruebasSemanticas: bateria automatica del analizador semantico y del
// traductor. No usa JUnit ni ninguna dependencia: se ejecuta con
//
//     java -cp "build;antlr-4.13.2-complete.jar" PruebasSemanticas
//
// desde la raiz del proyecto (o desde build/). Termina con codigo de
// salida 0 si todo pasa y 1 si algo falla.
//
// Cada archivo de prueba declara lo que espera en comentarios:
//   // ESPERADO: error linea=N columna=M mensaje contiene "texto"
//   // ESPERADO: advertencia linea=N columna=M mensaje contiene "texto"
//   // SALIDA_ESPERADA: una linea que el programa debe imprimir
//   // ENTRADA: una linea que el programa recibira por leer()
//
// Que se comprueba:
//  [1] Validos/semantica: cero errores; las advertencias coinciden.
//  [2] Su traduccion compila con javac sin ningun diagnostico.
//  [3] Si declaran SALIDA_ESPERADA, el Java compilado se EJECUTA y su
//      salida debe coincidir (asi se prueba que la traduccion conserva
//      el significado). JavaES no define punto de entrada; SOLO para
//      estas pruebas se invoca el metodo global principal().
//  [4] Invalidos/semanticos: los diagnosticos coinciden EXACTAMENTE en
//      tipo, linea, columna y fragmento de mensaje; cualquier
//      diagnostico de mas o de menos es un fallo.
//  [5] Ejemplos del menu: los validos pasan como en [1]-[3] y los
//      invalidos dan sus errores esperados (o se detienen antes de la
//      fase semantica si son lexicos/sintacticos).
//  [6] Casos extremos generados en memoria (programa vacio, anidamiento
//      profundo, 200 errores seguidos...).
// ----------------------------------------------------------------------
public class PruebasSemanticas {

    private static final Pattern ESPERADO = Pattern.compile(
        "ESPERADO:\\s*(error|advertencia)\\s+linea=(\\d+)\\s+columna=(\\d+)\\s+mensaje contiene \"(.*)\"\\s*$");
    private static final Pattern ESPERADO_EN_ARCHIVO = Pattern.compile("// ESPERADO:");
    private static final Pattern SALIDA = Pattern.compile("//\\s*SALIDA_ESPERADA: ?(.*)$");
    private static final Pattern ENTRADA = Pattern.compile("//\\s*ENTRADA: ?(.*)$");

    private static final List<String> fallos = new ArrayList<>();
    private static final PrintStream SALIDA_REAL = System.out;
    private static final PrintStream ERROR_REAL = System.err;

    /** Contador "pasaron / total" de una categoria. */
    private static final class Conteo {
        final String titulo;
        int total = 0;
        int bien = 0;

        Conteo(String titulo) {
            this.titulo = titulo;
        }

        void registrar(boolean paso) {
            total++;
            if (paso) {
                bien++;
            }
        }
    }

    private static final class Esperado {
        final boolean esError;
        final int linea;
        final int columna;
        final String fragmento;
        boolean encontrado = false;

        Esperado(boolean esError, int linea, int columna, String fragmento) {
            this.esError = esError;
            this.linea = linea;
            this.columna = columna;
            this.fragmento = fragmento;
        }

        @Override
        public String toString() {
            return (esError ? "error" : "advertencia") + " linea=" + linea + " columna=" + columna
                + " mensaje contiene \"" + fragmento + "\"";
        }
    }

    public static void main(String[] args) throws IOException {
        Path ejemplos = localizarEjemplos();
        if (ejemplos == null) {
            System.err.println("No se encontro la carpeta tests. Ejecute desde la raiz del proyecto o desde build/.");
            System.exit(2);
            return;
        }
        Conteo validos = new Conteo("[1] Validos: analisis sin errores");
        Conteo compilan = new Conteo("[2] Validos: la traduccion compila con javac");
        Conteo ejecutan = new Conteo("[3] Validos: la salida al ejecutar coincide");
        Conteo invalidos = new Conteo("[4] Invalidos: diagnosticos exactos");
        Conteo previos = new Conteo("[5] Ejemplos del menu (validos e invalidos)");
        Conteo extremos = new Conteo("[6] Robustez: casos extremos");
        Map<String, int[]> porItem = new TreeMap<>(); // item del catalogo -> {pasaron, total}

        System.out.println("=== PRUEBAS SEMANTICAS DE JAVAES ===\n");

        for (Path archivo : archivosDe(ejemplos.resolve("semantica").resolve("valid"))) {
            probarValido(archivo, validos, compilan, ejecutan);
        }
        for (Path archivo : archivosDe(ejemplos.resolve("semantica").resolve("invalid"))) {
            boolean paso = probarInvalido(archivo);
            invalidos.registrar(paso);
            String item = archivo.getFileName().toString().split("_")[0];
            int[] cuenta = porItem.computeIfAbsent(item, k -> new int[2]);
            cuenta[1]++;
            if (paso) {
                cuenta[0]++;
            }
        }
        // Ejemplos que muestra el menu (opciones 4 y 5)
        for (Path archivo : archivosDe(ejemplos.resolve("valid"))) {
            probarValido(archivo, previos, compilan, ejecutan);
        }
        for (Path archivo : archivosDe(ejemplos.resolve("invalid"))) {
            // Con lineas ESPERADO es un error semantico; sin ellas debe detenerse antes.
            previos.registrar(ESPERADO_EN_ARCHIVO.matcher(leer(archivo)).find()
                ? probarInvalido(archivo) : probarDetenidoAntes(archivo));
        }
        probarCasosExtremos(extremos);

        System.out.println("Resumen por item del catalogo (archivos de tests/semantica/invalid):");
        StringBuilder linea = new StringBuilder("  ");
        for (Map.Entry<String, int[]> e : porItem.entrySet()) {
            String celda = e.getKey() + " " + e.getValue()[0] + "/" + e.getValue()[1] + "   ";
            if (linea.length() + celda.length() > 78) {
                System.out.println(linea);
                linea = new StringBuilder("  ");
            }
            linea.append(celda);
        }
        System.out.println(linea + "\n");

        System.out.println("Resumen por categoria:");
        for (Conteo c : Arrays.asList(validos, compilan, ejecutan, invalidos, previos, extremos)) {
            System.out.printf("  %-48s %3d / %-3d %s%n", c.titulo, c.bien, c.total, c.bien == c.total ? "OK" : "FALLA");
        }
        System.out.println();
        if (fallos.isEmpty()) {
            System.out.println("RESULTADO: TODAS LAS PRUEBAS PASARON");
            System.exit(0);
        } else {
            System.out.println("RESULTADO: " + fallos.size() + " FALLO(S)");
            for (String f : fallos) {
                System.out.println("  - " + f);
            }
            System.exit(1);
        }
    }

    // ---- Localizacion de archivos ----------------------------------------

    private static Path localizarEjemplos() {
        for (String base : new String[] {"tests", "../tests"}) {
            Path p = Paths.get(base);
            if (Files.isDirectory(p)) {
                return p;
            }
        }
        return null;
    }

    /** Archivos .javaes de una carpeta (sin entrar en subcarpetas), en orden alfabetico. */
    private static List<Path> archivosDe(Path carpeta) throws IOException {
        List<Path> archivos = new ArrayList<>();
        if (!Files.isDirectory(carpeta)) {
            return archivos;
        }
        try (Stream<Path> lista = Files.list(carpeta)) {
            lista.filter(p -> p.getFileName().toString().endsWith(".javaes")).forEach(archivos::add);
        }
        Collections.sort(archivos);
        return archivos;
    }

    private static String leer(Path archivo) throws IOException {
        return new String(Files.readAllBytes(archivo), StandardCharsets.UTF_8);
    }

    // ---- Analisis con la consola en silencio --------------------------------

    // El pipeline imprime los errores sintacticos por System.err. Durante las
    // pruebas esa salida solo estorbaria, asi que se descarta.
    private static SemanticRunner.Resultado analizar(String texto) {
        PrintStream nulo = new PrintStream(new ByteArrayOutputStream());
        System.setErr(nulo);
        try {
            return SemanticRunner.analizarTexto(texto, true);
        } finally {
            System.setErr(ERROR_REAL);
        }
    }

    // ---- [1][2][3] Programas validos ---------------------------------------

    private static void probarValido(Path archivo, Conteo validos, Conteo compilan, Conteo ejecutan) throws IOException {
        String nombre = archivo.getParent().getFileName() + "/" + archivo.getFileName();
        String texto = leer(archivo);
        SemanticRunner.Resultado r = analizar(texto);

        List<String> problemas = compararDiagnosticos(texto, r);
        if (r.seAnalizoSemantica() && r.reporte.tieneErrores()) {
            problemas.add("un programa valido no debe tener errores semanticos");
        }
        validos.registrar(problemas.isEmpty());
        registrarFallos(nombre, problemas);
        if (!problemas.isEmpty() || r.traduccion == null) {
            return;
        }

        Path salidaClases = Files.createTempDirectory("javaes_pruebas_");
        try {
            List<String> errores = compilar(r.traduccion, salidaClases);
            compilan.registrar(errores.isEmpty());
            registrarFallos(nombre + " (javac)", errores);

            List<String> salidaEsperada = lineasCon(SALIDA, texto);
            if (errores.isEmpty() && !salidaEsperada.isEmpty()) {
                List<String> diferencias = ejecutarYComparar(r.traduccion, salidaClases, salidaEsperada,
                    lineasCon(ENTRADA, texto));
                ejecutan.registrar(diferencias.isEmpty());
                registrarFallos(nombre + " (ejecucion)", diferencias);
            }
        } finally {
            borrar(salidaClases);
        }
    }

    // Compila los .java generados con el compilador de Java del propio JDK.
    // Las fuentes se entregan desde memoria; solo los .class van a un
    // directorio temporal (nunca a la carpeta del proyecto).
    private static List<String> compilar(Map<String, String> fuentes, Path salidaClases) throws IOException {
        List<String> errores = new ArrayList<>();
        JavaCompiler compilador = ToolProvider.getSystemJavaCompiler();
        if (compilador == null) {
            errores.add("no hay compilador de Java disponible: ejecute las pruebas con un JDK, no con un JRE");
            return errores;
        }
        DiagnosticCollector<JavaFileObject> diagnosticos = new DiagnosticCollector<>();
        try (StandardJavaFileManager archivos =
                 compilador.getStandardFileManager(diagnosticos, null, StandardCharsets.UTF_8)) {
            archivos.setLocation(StandardLocation.CLASS_OUTPUT, Collections.singletonList(salidaClases.toFile()));
            List<JavaFileObject> unidades = new ArrayList<>();
            for (Map.Entry<String, String> f : fuentes.entrySet()) {
                final String codigo = f.getValue();
                unidades.add(new SimpleJavaFileObject(URI.create("string:///" + f.getKey()), JavaFileObject.Kind.SOURCE) {
                    @Override
                    public CharSequence getCharContent(boolean ignorarErrores) {
                        return codigo;
                    }
                });
            }
            boolean ok = compilador.getTask(null, archivos, diagnosticos, Arrays.asList("-proc:none", "-Xlint:-options"),
                null, unidades).call();
            for (Diagnostic<? extends JavaFileObject> d : diagnosticos.getDiagnostics()) {
                errores.add("javac " + d.getKind() + " en " + (d.getSource() == null ? "?" : d.getSource().getName())
                    + ":" + d.getLineNumber() + ": " + d.getMessage(null));
            }
            if (!ok && errores.isEmpty()) {
                errores.add("javac fallo sin dar diagnosticos");
            }
        }
        return errores;
    }

    // Carga las clases compiladas en un cargador aislado y ejecuta el metodo
    // global principal(), capturando lo que imprime.
    private static List<String> ejecutarYComparar(Map<String, String> fuentes, Path salidaClases,
                                                  List<String> esperada, List<String> entrada) throws IOException {
        List<String> problemas = new ArrayList<>();
        String paquete = "";
        Matcher m = Pattern.compile("^package ([\\w.]+);").matcher(fuentes.values().iterator().next());
        if (m.find()) {
            paquete = m.group(1) + ".";
        }
        ByteArrayOutputStream capturada = new ByteArrayOutputStream();
        InputStream entradaReal = System.in;
        try (URLClassLoader cargador = new URLClassLoader(new URL[] {salidaClases.toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            System.setOut(new PrintStream(capturada, true, "UTF-8"));
            System.setIn(new ByteArrayInputStream((String.join("\n", entrada) + "\n").getBytes(StandardCharsets.UTF_8)));
            Class<?> clase = cargador.loadClass(paquete + TablaSimbolos.NOMBRE_ENVOLTORIO);
            Method principal = clase.getDeclaredMethod("principal");
            principal.setAccessible(true);
            principal.invoke(null);
        } catch (InvocationTargetException e) {
            problemas.add("el programa traducido lanzo " + e.getCause());
        } catch (ReflectiveOperationException e) {
            problemas.add("declara SALIDA_ESPERADA pero no se pudo invocar el metodo global principal(): " + e);
        } finally {
            System.setOut(SALIDA_REAL);
            System.setIn(entradaReal);
        }
        if (!problemas.isEmpty()) {
            return problemas;
        }
        String texto = new String(capturada.toByteArray(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        List<String> real = new ArrayList<>(Arrays.asList(texto.split("\n", -1)));
        if (!real.isEmpty() && real.get(real.size() - 1).isEmpty()) {
            real.remove(real.size() - 1); // el salto de linea final no cuenta como linea
        }
        if (!real.equals(esperada)) {
            problemas.add("salida distinta.\n      esperada: " + esperada + "\n      obtenida: " + real);
        }
        return problemas;
    }

    // ---- [4] Programas invalidos ---------------------------------------------

    private static boolean probarInvalido(Path archivo) throws IOException {
        String nombre = archivo.getParent().getFileName() + "/" + archivo.getFileName();
        String texto = leer(archivo);
        SemanticRunner.Resultado r = analizar(texto);
        List<String> problemas = compararDiagnosticos(texto, r);
        if (r.seAnalizoSemantica() && r.reporte.tieneErrores() && r.traduccion != null) {
            problemas.add("hay errores semanticos pero se genero traduccion");
        }
        if (r.seAnalizoSemantica() && !r.reporte.tieneErrores()) {
            // Solo advertencias: no bloquean, asi que debe haber traduccion y debe compilar
            // (p. ej. el valor por defecto que se da a una local sin inicializar).
            if (r.traduccion == null) {
                problemas.add("no hay errores (solo advertencias) pero no se genero traduccion");
            } else {
                Path salidaClases = Files.createTempDirectory("javaes_pruebas_");
                try {
                    problemas.addAll(compilar(r.traduccion, salidaClases));
                } finally {
                    borrar(salidaClases);
                }
            }
        }
        registrarFallos(nombre, problemas);
        return problemas.isEmpty();
    }

    // Compara lo que el archivo dice esperar con lo que el analizador reporto.
    // Exige coincidencia exacta en ambos sentidos: todo lo esperado aparece y
    // no aparece nada que no se esperaba.
    private static List<String> compararDiagnosticos(String texto, SemanticRunner.Resultado r) {
        List<String> problemas = new ArrayList<>();
        if (r.errorInterno != null) {
            problemas.add("error interno: " + r.errorInterno);
            return problemas;
        }
        if (r.erroresSintacticos > 0) {
            problemas.add("el archivo tiene " + r.erroresSintacticos + " error(es) sintactico(s): no llego a la fase semantica");
            return problemas;
        }
        List<Esperado> esperados = new ArrayList<>();
        for (String linea : texto.split("\n")) {
            Matcher m = ESPERADO.matcher(linea.replace("\r", ""));
            if (m.find()) {
                esperados.add(new Esperado(m.group(1).equals("error"), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3)), m.group(4)));
            }
        }
        for (ReporteSemantico.Diagnostico d : r.reporte.ordenados()) {
            boolean coincide = false;
            for (Esperado e : esperados) {
                if (!e.encontrado && e.esError == d.esError && e.linea == d.linea && e.columna == d.columna
                        && d.mensaje.contains(e.fragmento)) {
                    e.encontrado = true;
                    coincide = true;
                    break;
                }
            }
            if (!coincide) {
                problemas.add("NO ESPERADO: " + d);
            }
        }
        for (Esperado e : esperados) {
            if (!e.encontrado) {
                problemas.add("FALTA: " + e);
            }
        }
        return problemas;
    }

    // ---- [5] Ejemplos del menu con errores lexicos o sintacticos ------------------

    private static boolean probarDetenidoAntes(Path archivo) throws IOException {
        SemanticRunner.Resultado r = analizar(leer(archivo));
        List<String> problemas = new ArrayList<>();
        if (r.errorInterno != null) {
            problemas.add("error interno: " + r.errorInterno);
        }
        if (r.erroresSintacticos == 0 || r.reporte != null) {
            problemas.add("se esperaba un error lexico/sintactico antes de la fase semantica");
        }
        registrarFallos("invalid/" + archivo.getFileName(), problemas);
        return problemas.isEmpty();
    }

    // ---- [6] Casos extremos ----------------------------------------------------

    private static void probarCasosExtremos(Conteo conteo) {
        extremo(conteo, "programa vacio", "", 0, 0);
        extremo(conteo, "solo comentarios", "// nada\n/* nada\n de nada */\n", 0, 0);
        extremo(conteo, "clase vacia", "clase Vacia { }", 0, 0);
        extremo(conteo, "metodo vacio sin salto final", "vacio f() { }", 0, 0);

        // 200 errores independientes: deben reportarse TODOS (no se detiene en el primero).
        StringBuilder muchos = new StringBuilder("vacio f() {\n");
        for (int i = 0; i < 200; i++) {
            muchos.append("    noExiste").append(i).append(" = 1;\n");
        }
        extremo(conteo, "200 errores seguidos", muchos + "}\n", 200, 0);

        // Un solo error raiz no debe multiplicarse: 1 identificador no declarado usado en una expresion enorme.
        StringBuilder larga = new StringBuilder("entero g() {\n    retornar fantasma");
        for (int i = 0; i < 2000; i++) {
            larga.append(" + ").append(i);
        }
        extremo(conteo, "expresion de 2000 operandos con 1 error", larga + ";\n}\n", 1, 0);

        StringBuilder anidado = new StringBuilder("vacio h(entero n) {\n");
        for (int i = 0; i < 150; i++) {
            anidado.append("si (n > ").append(i).append(") {\n");
        }
        anidado.append("imprimir(n);\n");
        for (int i = 0; i < 150; i++) {
            anidado.append("}\n");
        }
        extremo(conteo, "150 'si' anidados", anidado + "}\n", 0, 0);

        StringBuilder bucles = new StringBuilder("vacio k(entero n) {\n");
        for (int i = 0; i < 60; i++) {
            bucles.append("mientras (n > ").append(i).append(") {\n");
        }
        bucles.append("n--;\n");
        for (int i = 0; i < 60; i++) {
            bucles.append("}\n");
        }
        extremo(conteo, "60 bucles anidados", bucles + "}\n", 0, 0);

        // Anidamiento absurdo: puede agotar la pila. Solo se exige que el fallo sea CONTROLADO.
        StringBuilder parentesis = new StringBuilder("entero p = ");
        for (int i = 0; i < 20000; i++) {
            parentesis.append("(");
        }
        parentesis.append("1");
        for (int i = 0; i < 20000; i++) {
            parentesis.append(")");
        }
        extremo(conteo, "20000 parentesis anidados (fallo controlado)", parentesis + ";\n", -1, -1);
    }

    /** erroresEsperados = -1 significa "da igual el resultado, pero no debe escapar ninguna excepcion". */
    private static void extremo(Conteo conteo, String nombre, String programa, int erroresEsperados,
                                int advertenciasEsperadas) {
        List<String> problemas = new ArrayList<>();
        try {
            SemanticRunner.Resultado r = analizar(programa);
            if (erroresEsperados >= 0) {
                if (!r.seAnalizoSemantica()) {
                    problemas.add("no se completo el analisis: " + (r.errorInterno != null ? r.errorInterno
                        : r.erroresSintacticos + " error(es) sintactico(s)"));
                } else if (r.reporte.totalErrores() != erroresEsperados
                        || r.reporte.totalAdvertencias() != advertenciasEsperadas) {
                    problemas.add("se esperaban " + erroresEsperados + " error(es) y " + advertenciasEsperadas
                        + " advertencia(s); hubo " + r.reporte.totalErrores() + " y " + r.reporte.totalAdvertencias());
                }
            }
        } catch (Throwable t) {
            problemas.add("excepcion no controlada: " + t);
        }
        conteo.registrar(problemas.isEmpty());
        registrarFallos("caso extremo: " + nombre, problemas);
    }

    // ---- Utilidades --------------------------------------------------------------

    private static List<String> lineasCon(Pattern patron, String texto) {
        List<String> lineas = new ArrayList<>();
        for (String linea : texto.split("\n")) {
            Matcher m = patron.matcher(linea.replace("\r", ""));
            if (m.find()) {
                lineas.add(m.group(1));
            }
        }
        return lineas;
    }

    private static void registrarFallos(String nombre, List<String> problemas) {
        if (problemas.isEmpty()) {
            return;
        }
        System.out.println("FALLA " + nombre);
        for (String p : problemas) {
            System.out.println("      " + p);
            fallos.add(nombre + ": " + p.split("\n")[0]);
        }
    }

    private static void borrar(Path carpeta) throws IOException {
        try (Stream<Path> todo = Files.walk(carpeta)) {
            todo.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
        }
    }
}
