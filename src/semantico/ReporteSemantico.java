import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;

import java.util.ArrayList;
import java.util.List;

// ----------------------------------------------------------------------
// ReporteSemantico: equivalente a ParserErrorListener, pero para la fase
// semantica. Diferencias y su porque:
//
//  - ACUMULA los diagnosticos en lugar de imprimirlos al momento. El
//    analisis hace varios recorridos del arbol (declaraciones, tipos,
//    flujo), asi que los errores no se descubren en orden de linea. Al
//    acumular podemos ORDENARLOS por linea/columna y quitar DUPLICADOS
//    antes de mostrarlos.
//  - Distingue ERRORES (bloquean la traduccion) de ADVERTENCIAS (no la
//    bloquean), con contadores separados, como pide el criterio de clase.
//
// El formato de las cajas es el mismo que el de los errores sintacticos:
// System.err, columna en base 1 y descripcion sin tildes ni enies para
// que no se rompa en consolas de Windows.
// ----------------------------------------------------------------------
public class ReporteSemantico {

    /** Un error o advertencia con su ubicacion. */
    public static class Diagnostico {
        public final boolean esError;
        public final int linea;
        public final int columna;
        public final String mensaje;

        Diagnostico(boolean esError, int linea, int columna, String mensaje) {
            this.esError = esError;
            this.linea = linea;
            this.columna = columna;
            this.mensaje = mensaje;
        }

        @Override
        public String toString() {
            return (esError ? "error" : "advertencia") + " linea=" + linea + " columna=" + columna + " mensaje=" + mensaje;
        }
    }

    private final List<Diagnostico> diagnosticos = new ArrayList<>();

    // ---- Registro de errores -----------------------------------------

    public void error(Token ancla, String mensaje) {
        agregar(true, ancla, mensaje);
    }

    /** El ancla es el PRIMER token de la construccion (asi ubica javac las expresiones). */
    public void error(ParserRuleContext ancla, String mensaje) {
        agregar(true, ancla.getStart(), mensaje);
    }

    public void advertencia(Token ancla, String mensaje) {
        agregar(false, ancla, mensaje);
    }

    public void advertencia(ParserRuleContext ancla, String mensaje) {
        agregar(false, ancla.getStart(), mensaje);
    }

    /** Advertencia ubicada en la declaracion de un simbolo (p. ej. "nunca se usa"). */
    public void advertencia(Simbolo declaracion, String mensaje) {
        agregar(false, declaracion.linea, declaracion.columna, mensaje);
    }

    private void agregar(boolean esError, Token ancla, String mensaje) {
        // ANTLR cuenta las columnas desde 0; se muestran desde 1 (igual que el sintactico).
        agregar(esError, ancla.getLine(), ancla.getCharPositionInLine() + 1, mensaje);
    }

    private void agregar(boolean esError, int linea, int columna, String mensaje) {
        // Deduplicacion: mismo tipo + misma posicion + mismo mensaje = mismo problema.
        for (Diagnostico d : diagnosticos) {
            if (d.esError == esError && d.linea == linea && d.columna == columna && d.mensaje.equals(mensaje)) {
                return;
            }
        }
        diagnosticos.add(new Diagnostico(esError, linea, columna, mensaje));
    }

    // ---- Consultas (mismos nombres que ParserErrorListener) -----------

    public boolean tieneErrores() { return totalErrores() > 0; }

    public int totalErrores() { return contar(true); }

    public int totalAdvertencias() { return contar(false); }

    private int contar(boolean esError) {
        int n = 0;
        for (Diagnostico d : diagnosticos) {
            if (d.esError == esError) {
                n++;
            }
        }
        return n;
    }

    /** Todos los diagnosticos ordenados por linea y columna (a igual posicion, primero los errores). */
    public List<Diagnostico> ordenados() {
        List<Diagnostico> copia = new ArrayList<>(diagnosticos);
        copia.sort((a, b) -> {
            if (a.linea != b.linea) {
                return Integer.compare(a.linea, b.linea);
            }
            if (a.columna != b.columna) {
                return Integer.compare(a.columna, b.columna);
            }
            if (a.esError != b.esError) {
                return a.esError ? -1 : 1;
            }
            return a.mensaje.compareTo(b.mensaje);
        });
        return copia;
    }

    // ---- Salida --------------------------------------------------------

    /** Imprime todas las cajas en orden. Errores y advertencias se numeran por separado. */
    public void imprimir() {
        int numError = 0;
        int numAdvertencia = 0;
        for (Diagnostico d : ordenados()) {
            String titulo = d.esError
                ? "ERROR SEMANTICO #" + (++numError)
                : "ADVERTENCIA SEMANTICA #" + (++numAdvertencia);
            System.err.println();
            System.err.println("+-----------------------------------------------------+");
            System.err.println("|           " + titulo);
            System.err.println("+-----------------------------------------------------+");
            System.err.printf("| Linea:       %-38d |\n", d.linea);
            System.err.printf("| Columna:     %-38d |\n", d.columna);
            System.err.println("+-----------------------------------------------------+");
            System.err.println("| Descripcion: " + d.mensaje);
            System.err.println("+-----------------------------------------------------+");
            System.err.println();
        }
        System.err.flush();
    }
}
