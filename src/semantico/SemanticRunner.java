import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Token;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;

// ----------------------------------------------------------------------
// SemanticRunner: orquesta el pipeline completo, con el mismo patron que
// ParserRunner (leer archivo -> lexer -> tokens -> parser -> ...):
//
//   lexico -> sintactico -> [solo si no hubo errores] semantico
//          -> [solo si no hubo errores semanticos] traduccion a Java
//
// Regla del proyecto (la misma que ya aplica ParserRunner.mostrarArbol):
// si hay errores lexicos o sintacticos NO existe una derivacion valida
// del programa, asi que no tiene sentido analizar su significado.
// Un error lexico siempre termina en error sintactico (ninguna regla de
// la gramatica acepta los tokens ERROR_LEXICO ni IDENTIFICADOR_INVALIDO),
// por eso basta con comprobar que el analisis sintactico quedo limpio.
// ----------------------------------------------------------------------
public class SemanticRunner {

    // La traduccion a Java se genera pero NO se muestra. El equipo puede
    // activar esta constante cuando decida mostrarla; hasta entonces queda
    // disponible por codigo en Resultado.traduccion.
    public static final boolean MOSTRAR_TRADUCCION = false;

    /** Todo lo que produjo el pipeline para un programa. */
    public static class Resultado {
        public int erroresSintacticos = 0;
        public ReporteSemantico reporte = null;         // null si no se llego a la fase semantica
        public Map<String, String> traduccion = null;   // archivo .java -> codigo; null si hubo errores
        public String errorInterno = null;              // fallo inesperado, ya controlado
        public String clasePrincipal = null;            // clase con main (con paquete); null si no hay
        public boolean usaLeer = false;                 // el programa pide datos al usuario

        public boolean seAnalizoSemantica() {
            return reporte != null && errorInterno == null;
        }
    }

    // Nucleo del pipeline. No imprime nada de la fase semantica: devuelve el
    // resultado para que quien llama decida (el menu lo imprime; las pruebas lo
    // comparan). 'mostrarErroresSintacticos' conecta el ParserErrorListener del
    // proyecto, que imprime sus cajas mientras se analiza.
    public static Resultado analizarTexto(String texto, boolean mostrarErroresSintacticos) {
        Resultado resultado = new Resultado();
        try {
            JavaESLexer lexer = new JavaESLexer(CharStreams.fromString(texto));
            CommonTokenStream tokens = new CommonTokenStream(lexer);
            JavaESParser parser = new JavaESParser(tokens);
            parser.removeErrorListeners();
            if (mostrarErroresSintacticos) {
                parser.addErrorListener(new ParserErrorListener());
            }
            JavaESParser.ProgramaContext arbol = parser.programa();
            resultado.erroresSintacticos = parser.getNumberOfSyntaxErrors();
            if (resultado.erroresSintacticos > 0) {
                return resultado; // sin derivacion valida no hay analisis semantico
            }

            TablaSimbolos tabla = new TablaSimbolos();
            ArbolDecorado decorado = new ArbolDecorado();
            ReporteSemantico reporte = new ReporteSemantico();
            resultado.reporte = reporte;

            // Los tres recorridos corren siempre, aunque el anterior encuentre
            // errores: se quiere la lista COMPLETA de errores, no solo el primero.
            new RecolectorDeclaraciones(tabla, reporte, decorado).recolectar(arbol);
            new AnalizadorSemantico(tabla, reporte, decorado).analizar(arbol);
            new AnalizadorFlujo(decorado, reporte).analizar(arbol);

            // La traduccion solo existe para programas sin errores semanticos.
            if (!reporte.tieneErrores()) {
                resultado.traduccion = TraductorJava.traducir(arbol, tabla, decorado);
                resultado.usaLeer = decorado.usaLeer;
                if (TraductorJava.tienePuntoDeEntrada(tabla)) {
                    resultado.clasePrincipal = paqueteDe(arbol) + TablaSimbolos.NOMBRE_ENVOLTORIO;
                }
            }
        } catch (StackOverflowError e) {
            // Programas con miles de niveles de anidamiento agotan la pila de la
            // recursion (del parser de ANTLR o de los recorridos). Se informa en
            // vez de dejar caer el programa.
            resultado.errorInterno = "el programa tiene demasiados niveles de anidamiento para ser analizado";
        } catch (RuntimeException e) {
            resultado.errorInterno = "fallo inesperado del analizador (" + e + ")";
        }
        return resultado;
    }

    /** Prefijo "mi.paquete." de las clases generadas; "" si el programa no declara paquete. */
    private static String paqueteDe(JavaESParser.ProgramaContext programa) {
        for (JavaESParser.ElementoGlobalContext e : programa.elementoGlobal()) {
            if (e.paqueteDecl() != null) {
                return e.paqueteDecl().rutaCalificada().getText() + ".";
            }
        }
        return "";
    }

    /** Opcion de menu: analisis semantico de un archivo. */
    public static void ejecutarSemantico(String rutaArchivo) {
        String texto = leerArchivo(rutaArchivo);
        if (texto != null) {
            imprimirResultado(analizarTexto(texto, true));
        }
    }

    // Opcion de menu: las tres fases seguidas, deteniendose en la primera que encuentre
    // errores. Devuelve el resultado, o null si se detuvo antes de la fase semantica.
    public static Resultado ejecutarCompleto(String rutaArchivo) {
        LexerRunner.ejecutarLexico(rutaArchivo); // tabla de tokens y errores lexicos (fase ya existente)
        String texto = leerArchivo(rutaArchivo);
        if (texto == null) {
            return null;
        }
        System.err.flush();
        if (tieneErroresLexicos(texto)) {
            System.out.println(" Análisis detenido: hay errores léxicos. No se continúa con las fases sintáctica y semántica.\n");
            return null;
        }
        ParserRunner.ejecutarParser(rutaArchivo); // fase ya existente: imprime sus errores y su resumen
        Resultado resultado = analizarTexto(texto, false); // false: los errores sintacticos ya se mostraron
        if (resultado.erroresSintacticos > 0) {
            System.out.println(" Análisis detenido: hay errores sintácticos. No se continúa con el análisis semántico.\n");
            return resultado;
        }
        imprimirResultado(resultado);
        return resultado;
    }

    static String leerArchivo(String rutaArchivo) {
        try {
            return new String(Files.readAllBytes(Paths.get(rutaArchivo)), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ex) {
            System.err.println(" Error leyendo archivo: " + ex.getMessage());
            return null;
        }
    }

    // Mismo criterio que LexerRunner: un token ERROR_LEXICO o
    // IDENTIFICADOR_INVALIDO es un error lexico. Aqui solo se necesita saber
    // SI hay alguno (LexerRunner ya los mostro) para decidir si se continua.
    private static boolean tieneErroresLexicos(String texto) {
        CommonTokenStream tokens = new CommonTokenStream(new JavaESLexer(CharStreams.fromString(texto)));
        tokens.fill();
        for (Token t : tokens.getTokens()) {
            if (t.getType() == JavaESLexer.ERROR_LEXICO || t.getType() == JavaESLexer.IDENTIFICADOR_INVALIDO) {
                return true;
            }
        }
        return false;
    }

    private static void imprimirResultado(Resultado r) {
        if (r.seAnalizoSemantica()) {
            r.reporte.imprimir(); // cajas de errores y advertencias, ordenadas (System.err)
        }
        System.err.flush();
        System.out.println("\n╔═══════════════════════════════════════════════════════════╗");
        System.out.println("║         ANÁLISIS SEMÁNTICO                                ║");
        System.out.println("╚═══════════════════════════════════════════════════════════╝\n");

        if (r.errorInterno != null) {
            System.out.println(" No se pudo completar el análisis semántico: " + r.errorInterno + ".\n");
        } else if (r.erroresSintacticos > 0) {
            System.out.println(" No se puede realizar el análisis semántico.");
            System.out.println("   El programa tiene " + r.erroresSintacticos
                + " error(es) léxico(s)/sintáctico(s): no existe una derivación válida que analizar.");
            System.out.println("   Corrija los errores reportados arriba y vuelva a analizar.\n");
        } else if (r.reporte.tieneErrores()) {
            System.out.println(" Se detectaron " + r.reporte.totalErrores() + " error(es) semántico(s) y "
                + r.reporte.totalAdvertencias() + " advertencia(s).");
            System.out.println("   No se genera la traducción a Java: corrija los errores reportados arriba.\n");
        } else if (r.reporte.totalAdvertencias() > 0) {
            System.out.println(" Análisis semántico completado sin errores (" + r.reporte.totalAdvertencias()
                + " advertencia(s)).\n");
        } else {
            System.out.println(" Análisis semántico completado sin errores.\n");
        }

        if (MOSTRAR_TRADUCCION && r.traduccion != null) {
            for (Map.Entry<String, String> archivo : r.traduccion.entrySet()) {
                System.out.println("// ===== " + archivo.getKey() + " =====");
                System.out.println(archivo.getValue());
            }
        }
        System.out.flush();
    }
}
