import org.antlr.v4.runtime.Token;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

// ----------------------------------------------------------------------
// ReglasDeclaracion: validaciones comunes a TODA declaracion (nombre y
// modificadores). Estan aqui, separadas, porque las usan los dos
// recorridos: el de declaraciones (clases, atributos, metodos, globales)
// y el de cuerpos (variables locales y parametros).
// ----------------------------------------------------------------------
public final class ReglasDeclaracion {

    private ReglasDeclaracion() { }

    // Palabras reservadas de Java. En JavaES son identificadores normales
    // (el lexer los ve como IDENTIFICADOR), pero al traducir quedarian como
    // nombres en Java y el resultado no compilaria: "int class = 5;".
    private static final Set<String> RESERVADAS_JAVA = new HashSet<>(Arrays.asList(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
        "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
        "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
        "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
        "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
        "volatile", "while", "true", "false", "null", "_",
        // 'yield' no es palabra reservada estricta, pero Java restringe tanto su
        // uso (no se puede llamar sin calificar ni usar como tipo) que se prohibe.
        "yield"));

    // Nombres que usa el propio codigo Java generado. Si el usuario los
    // declarara, taparian a los del traductor (p. ej. una variable 'System'
    // romperia "System.out.println").
    private static final Set<String> RESERVADAS_TRADUCTOR = new HashSet<>(Arrays.asList(
        TablaSimbolos.NOMBRE_ENVOLTORIO, TablaSimbolos.NOMBRE_APOYO, "System", "String"));

    // Java no permite clases con estos nombres (son identificadores restringidos).
    private static final Set<String> NO_VALIDAS_PARA_CLASE = new HashSet<>(Arrays.asList(
        "var", "record", "sealed", "permits"));

    // Para sugerir la palabra correcta cuando alguien escribe Java en vez de JavaES.
    private static final Map<String, String> EQUIVALENTE_JAVAES = new HashMap<>();
    static {
        EQUIVALENTE_JAVAES.put("int", "entero");
        EQUIVALENTE_JAVAES.put("double", "decimal");
        EQUIVALENTE_JAVAES.put("float", "decimal");
        EQUIVALENTE_JAVAES.put("boolean", "booleano");
        EQUIVALENTE_JAVAES.put("char", "caracter");
        EQUIVALENTE_JAVAES.put("void", "vacio");
        EQUIVALENTE_JAVAES.put("true", "verdadero");
        EQUIVALENTE_JAVAES.put("false", "falso");
        EQUIVALENTE_JAVAES.put("null", "nulo");
        EQUIVALENTE_JAVAES.put("this", "este");
    }

    public static boolean esReservadaDeJava(String nombre) {
        return RESERVADAS_JAVA.contains(nombre);
    }

    /** Texto " (en JavaES se escribe 'entero')" si el nombre es una palabra de Java con equivalente; si no, "". */
    public static String sugerencia(String nombre) {
        String equivalente = EQUIVALENTE_JAVAES.get(nombre);
        return equivalente == null ? "" : " (en JavaES se escribe '" + equivalente + "')";
    }

    // ---- Nombre ----------------------------------------------------------

    // Verifica que el nombre declarado tambien sea un identificador valido en
    // Java. 'queEs' completa el mensaje: "la clase", "la variable", etc.
    public static void validarNombre(Token id, String queEs, boolean esClase, ReporteSemantico reporte) {
        String nombre = id.getText();
        if (RESERVADAS_JAVA.contains(nombre)) {
            reporte.error(id, "'" + nombre + "' es una palabra reservada de Java y no puede usarse como nombre de "
                + queEs + ": la traduccion a Java no compilaria");
        } else if (RESERVADAS_TRADUCTOR.contains(nombre)) {
            reporte.error(id, "'" + nombre + "' esta reservado para el codigo Java generado y no puede usarse como nombre de "
                + queEs);
        } else if (esClase && NO_VALIDAS_PARA_CLASE.contains(nombre)) {
            reporte.error(id, "'" + nombre + "' no puede usarse como nombre de clase en Java");
        } else if (!esIdentificadorJava(nombre)) {
            // El lexer acepta el rango Unicode 00C0-017F completo, que incluye
            // los simbolos de multiplicar y dividir; Java no los admite.
            reporte.error(id, "el nombre '" + nombre + "' contiene un caracter que Java no admite en identificadores");
        }
    }

    private static boolean esIdentificadorJava(String nombre) {
        if (nombre.isEmpty() || !Character.isJavaIdentifierStart(nombre.codePointAt(0))) {
            return false;
        }
        for (int i = 0; i < nombre.length(); i++) {
            if (!Character.isJavaIdentifierPart(nombre.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    // ---- Modificadores ---------------------------------------------------

    public enum Lugar { CLASE, MIEMBRO, LOCAL }

    // Valida la lista de modificadores segun donde aparece y devuelve el
    // conjunto (sin repetidos) para guardarlo en el simbolo.
    //   CLASE   -> solo publico y final (Java no admite clases de nivel
    //              superior privadas, protegidas ni estaticas).
    //   MIEMBRO -> atributos, metodos y globales: todos permitidos.
    //   LOCAL   -> solo final.
    public static Set<String> validarModificadores(JavaESParser.ModificadoresContext ctx, Lugar lugar,
                                                   ReporteSemantico reporte) {
        Set<String> vistos = new LinkedHashSet<>();
        if (ctx == null) {
            return vistos;
        }
        String visibilidad = null;
        for (JavaESParser.ModificadorContext m : ctx.modificador()) {
            String texto = m.getText();
            Token ancla = m.getStart();
            if (!vistos.add(texto)) {
                reporte.error(ancla, "modificador '" + texto + "' repetido");
                continue;
            }
            boolean esVisibilidad = texto.equals("publico") || texto.equals("privado") || texto.equals("protegido");
            if (lugar == Lugar.LOCAL && !texto.equals("final")) {
                reporte.error(ancla, "el modificador '" + texto + "' no se permite en una variable local (solo 'final')");
            } else if (lugar == Lugar.CLASE && !texto.equals("publico") && !texto.equals("final")) {
                reporte.error(ancla, "una clase no puede declararse '" + texto + "' (solo 'publico' o 'final')");
            } else if (esVisibilidad) {
                if (visibilidad != null) {
                    reporte.error(ancla, "modificadores de visibilidad contradictorios: '" + visibilidad
                        + "' y '" + texto + "'");
                } else {
                    visibilidad = texto;
                }
            }
        }
        return vistos;
    }
}
