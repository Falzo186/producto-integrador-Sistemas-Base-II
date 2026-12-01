import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

// ----------------------------------------------------------------------
// EjecutorJava: ultima etapa del proyecto. Toma la traduccion y:
//   1. la GUARDA como archivos .java en salida/<nombre del programa>/;
//   2. la COMPILA con el compilador del JDK (el mismo que usa javac);
//   3. la EJECUTA, si el programa tiene "vacio principal()".
//
// Por que compilar tambien detecta errores: el analizador semantico revisa
// todo lo escrito en JavaES, pero no los miembros de las clases de Java
// (Math, Random, listas...). Si el programa usa mal alguno, quien lo
// descubre es el compilador de Java, y aqui se muestra su mensaje.
//
// El programa traducido se ejecuta en OTRO proceso: si falla, se cicla o
// llama a algo que termine la maquina virtual, el menu sigue funcionando.
// ----------------------------------------------------------------------
public class EjecutorJava {

    private static final int SEGUNDOS_MAXIMOS = 10;           // programas sin entrada
    private static final int SEGUNDOS_MAXIMOS_CON_LEER = 120; // el usuario necesita tiempo para escribir
    private static final int LINEAS_MAXIMAS = 500;            // evita inundar la consola

    public static void traducirCompilarEjecutar(String rutaArchivo, Scanner entrada) {
        String texto = SemanticRunner.leerArchivo(rutaArchivo);
        if (texto == null) {
            return;
        }
        SemanticRunner.Resultado r = SemanticRunner.analizarTexto(texto, true);
        System.err.flush();
        titulo("TRADUCCIÓN A JAVA");
        if (r.errorInterno != null) {
            System.out.println(" No se pudo analizar el programa: " + r.errorInterno + ".\n");
            return;
        }
        if (r.erroresSintacticos > 0) {
            System.out.println(" No se puede traducir: el programa tiene errores léxicos/sintácticos.\n");
            return;
        }
        if (r.traduccion == null) {
            r.reporte.imprimir();
            System.out.println(" No se puede traducir: el programa tiene " + r.reporte.totalErrores()
                + " error(es) semántico(s).\n");
            return;
        }
        if (r.traduccion.isEmpty()) {
            System.out.println(" El programa no tiene nada que traducir.\n");
            return;
        }
        if (r.reporte.totalAdvertencias() > 0) {
            r.reporte.imprimir(); // las advertencias no bloquean, pero conviene verlas
        }

        try {
            Path carpeta = carpetaDeSalida(rutaArchivo);
            Path clases = carpeta.resolve("clases");
            List<File> fuentes = guardar(r.traduccion, carpeta, clases);
            if (fuentes == null) {
                return;
            }
            System.out.println(" Archivos generados en " + carpeta.toAbsolutePath().normalize() + ":");
            for (File f : fuentes) {
                System.out.println("   - " + f.getName());
            }
            System.out.print("\n¿Mostrar el código Java? (1=sí, 2=no): ");
            if (entrada.nextLine().trim().equals("1")) {
                for (Map.Entry<String, String> archivo : r.traduccion.entrySet()) {
                    System.out.println("\n// ===== " + archivo.getKey() + " =====");
                    System.out.print(archivo.getValue());
                }
            }

            titulo("COMPILACIÓN CON JAVA");
            List<String> errores = compilar(fuentes, clases);
            if (!errores.isEmpty()) {
                System.out.println(" El compilador de Java rechazó la traducción:\n");
                for (String e : errores) {
                    System.out.println("   " + e);
                }
                System.out.println("\n Suele deberse a un uso incorrecto de una clase de Java (Math, Random,");
                System.out.println(" listas, excepciones...), que el analizador de JavaES no verifica.\n");
                return;
            }
            System.out.println(" Compilación exitosa, sin errores.\n");

            titulo("EJECUCIÓN");
            if (r.clasePrincipal == null) {
                System.out.println(" El programa no tiene punto de entrada, así que no se ejecuta.");
                System.out.println(" Para ejecutarlo agregue un método global:  vacio principal() { ... }\n");
                return;
            }
            ejecutar(r.clasePrincipal, clases, r.usaLeer);
        } catch (IOException e) {
            System.out.println(" No se pudo generar o ejecutar el programa: " + e.getMessage() + "\n");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println(" Ejecución interrumpida.\n");
        }
    }

    private static void titulo(String texto) {
        System.out.println("\n╔═══════════════════════════════════════════════════════════╗");
        System.out.printf("║         %-50s║%n", texto);
        System.out.println("╚═══════════════════════════════════════════════════════════╝\n");
    }

    // ---- Guardar -----------------------------------------------------------

    /** salida/<nombre> en la raiz del proyecto (el menu puede ejecutarse desde la raiz o desde build/). */
    static Path carpetaDeSalida(String rutaArchivo) {
        Path raiz = Files.isDirectory(Paths.get("grammar")) || !Files.isDirectory(Paths.get("..", "grammar"))
            ? Paths.get(".") : Paths.get("..");
        String nombre = Paths.get(rutaArchivo).getFileName().toString().replaceFirst("\\.javaes$", "");
        return raiz.resolve("salida").resolve(nombre);
    }

    // Escribe los .java. Antes borra lo generado en una ejecucion anterior del
    // mismo programa (solo .java y la carpeta de clases) para no mezclar versiones.
    static List<File> guardar(Map<String, String> traduccion, Path carpeta, Path clases) throws IOException {
        Set<String> nombres = new HashSet<>();
        for (String nombre : traduccion.keySet()) {
            // Windows no distingue mayusculas en los nombres de archivo.
            if (!nombres.add(nombre.toLowerCase(Locale.ROOT))) {
                System.out.println(" Hay clases cuyos nombres solo difieren en mayúsculas (" + nombre
                    + "): no se pueden guardar en archivos distintos. Cambie el nombre de una.\n");
                return null;
            }
        }
        Files.createDirectories(carpeta);
        try (Stream<Path> anteriores = Files.list(carpeta)) {
            for (Path p : (Iterable<Path>) anteriores::iterator) {
                if (p.toString().endsWith(".java")) {
                    Files.delete(p);
                }
            }
        }
        if (Files.exists(clases)) {
            try (Stream<Path> todo = Files.walk(clases)) {
                todo.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
            }
        }
        Files.createDirectories(clases);
        List<File> fuentes = new ArrayList<>();
        for (Map.Entry<String, String> archivo : traduccion.entrySet()) {
            Path destino = carpeta.resolve(archivo.getKey());
            Files.write(destino, archivo.getValue().getBytes(StandardCharsets.UTF_8));
            fuentes.add(destino.toFile());
        }
        return fuentes;
    }

    // ---- Compilar ------------------------------------------------------------

    /** Devuelve los errores del compilador de Java (lista vacia = compilo bien). */
    static List<String> compilar(List<File> fuentes, Path clases) throws IOException {
        List<String> errores = new ArrayList<>();
        JavaCompiler compilador = ToolProvider.getSystemJavaCompiler();
        if (compilador == null) {
            errores.add("No hay compilador de Java: ejecute el programa con un JDK (ejecutar.bat usa el incluido).");
            return errores;
        }
        DiagnosticCollector<JavaFileObject> diagnosticos = new DiagnosticCollector<>();
        try (StandardJavaFileManager archivos =
                 compilador.getStandardFileManager(diagnosticos, null, StandardCharsets.UTF_8)) {
            List<String> opciones = Arrays.asList("-d", clases.toString(), "-encoding", "UTF-8",
                "-proc:none", "-Xlint:-options");
            boolean ok = compilador.getTask(null, archivos, diagnosticos, opciones, null,
                archivos.getJavaFileObjectsFromFiles(fuentes)).call();
            for (Diagnostic<? extends JavaFileObject> d : diagnosticos.getDiagnostics()) {
                if (d.getKind() == Diagnostic.Kind.ERROR) {
                    String donde = d.getSource() == null ? "" : new File(d.getSource().getName()).getName()
                        + " linea " + d.getLineNumber() + ": ";
                    errores.add(donde + d.getMessage(null));
                }
            }
            if (!ok && errores.isEmpty()) {
                errores.add("La compilación falló sin indicar el motivo.");
            }
        }
        return errores;
    }

    // ---- Ejecutar --------------------------------------------------------------

    private static void ejecutar(String clasePrincipal, Path clases, boolean usaLeer)
            throws IOException, InterruptedException {
        String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        // Los programas traducidos usan la misma codificacion de salida que este proceso lee.
        ProcessBuilder constructor = new ProcessBuilder(java, "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8",
            "-Dstderr.encoding=UTF-8", "-cp", clases.toString(), clasePrincipal);
        constructor.redirectErrorStream(true);
        if (usaLeer) {
            // El programa lee directamente del teclado.
            constructor.redirectInput(ProcessBuilder.Redirect.INHERIT);
            System.out.println(" El programa pide datos: escriba cada uno y presione Enter.\n");
        }
        Process proceso = constructor.start();
        if (!usaLeer) {
            proceso.getOutputStream().close();
        }

        boolean[] demasiadaSalida = {false};
        Thread lector = new Thread(() -> {
            try (BufferedReader salida = new BufferedReader(
                    new InputStreamReader(proceso.getInputStream(), StandardCharsets.UTF_8))) {
                String linea;
                int lineas = 0;
                while ((linea = salida.readLine()) != null) {
                    System.out.println(linea);
                    if (++lineas >= LINEAS_MAXIMAS) {
                        demasiadaSalida[0] = true;
                        proceso.destroyForcibly();
                        break;
                    }
                }
            } catch (IOException e) {
                // El proceso se detuvo mientras se leia: no queda nada por mostrar.
            }
        });
        lector.setDaemon(true);
        lector.start();

        int limite = usaLeer ? SEGUNDOS_MAXIMOS_CON_LEER : SEGUNDOS_MAXIMOS;
        boolean termino = proceso.waitFor(limite, TimeUnit.SECONDS);
        if (!termino) {
            proceso.destroyForcibly();
            proceso.waitFor();
        }
        lector.join(5000);

        if (demasiadaSalida[0]) {
            System.out.println("\n Se detuvo el programa: imprimió más de " + LINEAS_MAXIMAS
                + " líneas (¿un ciclo o una recursión que no termina?).\n");
        } else if (!termino) {
            System.out.println("\n Se detuvo el programa: tardó más de " + limite
                + " segundos (¿un ciclo o una recursión que no termina?).\n");
        } else if (proceso.exitValue() != 0) {
            System.out.println("\n El programa terminó con un error en tiempo de ejecución (código "
                + proceso.exitValue() + ").\n");
        } else {
            System.out.println("\n Ejecución terminada correctamente.\n");
        }
    }
}
