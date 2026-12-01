// ----------------------------------------------------------------------
// SimboloVariable: variable global, atributo, parametro o variable local.
// ----------------------------------------------------------------------
public class SimboloVariable extends Simbolo {

    public enum Clase { GLOBAL, ATRIBUTO, PARAMETRO, LOCAL }

    public final Tipo tipo;
    public final Clase clase;

    // Se declaro con "= expresion". Importa para: 'final' sin valor, asignacion
    // definida y para que el traductor sepa si debe poner un valor por defecto.
    public boolean tieneInicializador = false;

    // Posicion del identificador en la secuencia de tokens. Solo se usa para
    // detectar referencias adelantadas entre atributos (regla de Java).
    public int posicion = -1;

    // Si es 'final' con inicializador constante, su valor (Integer, Double,
    // Boolean, Character o String). Java llama a esto "variable constante" y
    // permite usarla en 'caso' y en condiciones que deciden el flujo.
    public Object valorConstante = null;

    // Parametro de 'capturar': no se avisa si no se usa (es lo habitual).
    public boolean esDeCaptura = false;

    // Redeclaracion erronea: ya se reporto, no debe generar mas avisos.
    public boolean esDuplicado = false;

    public SimboloVariable(String nombre, Tipo tipo, Clase clase, int linea, int columna) {
        super(nombre, linea, columna);
        this.tipo = tipo;
        this.clase = clase;
    }

    /** Texto para mensajes: "la variable local", "el parametro", etc. */
    public String descripcion() {
        switch (clase) {
            case GLOBAL: return "la variable global";
            case ATRIBUTO: return "el atributo";
            case PARAMETRO: return "el parametro";
            default: return "la variable local";
        }
    }

    /** Igual que descripcion() pero precedida de "a": "al parametro", "a la variable local". */
    public String descripcionConA() {
        String d = descripcion();
        return d.startsWith("el ") ? "al " + d.substring(3) : "a " + d;
    }
}
