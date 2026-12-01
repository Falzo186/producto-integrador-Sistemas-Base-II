// ----------------------------------------------------------------------
// Atributos: los ATRIBUTOS SINTETIZADOS de una expresion. Cada regla de
// expresion de la gramatica "sube" este objeto hacia su padre: el padre
// combina los de sus hijos para calcular el suyo (analisis dirigido por
// sintaxis).
//
//   tipo       -> tipo de la expresion.
//   constante  -> su valor si se conoce al compilar (Integer, Double,
//                 Boolean, Character o String); null si no es constante.
//   esVariable -> si la expresion denota una variable (se le puede
//                 asignar o aplicar ++/--). Es el "valor-L".
//   simbolo    -> la declaracion a la que se refiere, cuando se conoce.
// ----------------------------------------------------------------------
public final class Atributos {

    public static final Atributos ERROR = new Atributos(Tipo.ERROR, null, false, null);

    public final Tipo tipo;
    public final Object constante;
    public final boolean esVariable;
    public final Simbolo simbolo;

    private Atributos(Tipo tipo, Object constante, boolean esVariable, Simbolo simbolo) {
        this.tipo = tipo;
        this.constante = constante;
        this.esVariable = esVariable;
        this.simbolo = simbolo;
    }

    /** Un valor calculado: no es variable ni constante. */
    public static Atributos valor(Tipo tipo) {
        return new Atributos(tipo, null, false, null);
    }

    /** Un valor conocido al compilar (constante == null equivale a valor(tipo)). */
    public static Atributos constante(Tipo tipo, Object constante) {
        return new Atributos(tipo, constante, false, null);
    }

    /** Una variable; 'constante' es su valor si es una variable 'final' constante. */
    public static Atributos variable(Tipo tipo, SimboloVariable simbolo, Object constante) {
        return new Atributos(tipo, constante, true, simbolo);
    }
}
