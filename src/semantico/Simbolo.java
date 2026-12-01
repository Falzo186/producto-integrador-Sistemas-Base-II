import java.util.LinkedHashSet;
import java.util.Set;

// ----------------------------------------------------------------------
// Simbolo: una entrada de la tabla de simbolos (algo que el programa
// DECLARA: variable, metodo o clase). Guarda donde se declaro para que
// los mensajes puedan decir "(primera declaracion en la linea N)".
//
// Son registros de datos: por eso los campos son publicos y casi todos
// 'final'. La logica vive en los analizadores, no aqui.
// ----------------------------------------------------------------------
public abstract class Simbolo {
    public final String nombre;
    public final int linea;      // linea de la declaracion (base 1)
    public final int columna;    // columna de la declaracion (base 1)

    // Modificadores tal como se escriben en JavaES: publico, privado,
    // protegido, estatico, final.
    public final Set<String> modificadores = new LinkedHashSet<>();

    // Clase donde se declaro (la clase envoltorio para lo global; null en locales).
    public SimboloClase propietaria;

    // Veces que el programa lo usa. Sirve para las advertencias de "nunca se usa".
    public int usos = 0;

    protected Simbolo(String nombre, int linea, int columna) {
        this.nombre = nombre;
        this.linea = linea;
        this.columna = columna;
    }

    public boolean esFinal() { return modificadores.contains("final"); }
    public boolean esPrivado() { return modificadores.contains("privado"); }
    public boolean esPublico() { return modificadores.contains("publico"); }
    public boolean esProtegido() { return modificadores.contains("protegido"); }

    /** Lo global se traduce como miembro 'static' de la clase envoltorio: cuenta como estatico. */
    public boolean esEstatico() {
        return modificadores.contains("estatico") || (propietaria != null && propietaria.esEnvoltorio);
    }
}
