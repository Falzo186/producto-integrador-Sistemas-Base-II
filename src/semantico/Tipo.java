// ----------------------------------------------------------------------
// Tipo: representa un tipo de datos de JavaES durante el analisis semantico.
//
// Por que una clase y no solo un enum: los tipos primitivos son fijos, pero
// los tipos-clase llevan nombre ("Persona"), y los tipos externos (clases
// de Java importadas o de java.lang) llevan ademas la clase real del JDK
// para poder consultar su jerarquia (se usa en 'capturar').
//
// Dos categorias especiales evitan errores en cascada:
//   ERROR       -> la expresion ya produjo un error; cualquier operacion
//                  sobre ella se acepta EN SILENCIO (no se repite el error).
//   DESCONOCIDO -> tipo externo cuyos miembros no conocemos (biblioteca de
//                  Java); nunca genera errores porque no podemos verificarlo.
// ----------------------------------------------------------------------
public final class Tipo {

    public enum Categoria { ENTERO, DECIMAL, CADENA, BOOLEANO, CARACTER, VACIO, NULO, CLASE, DESCONOCIDO, ERROR }

    public static final Tipo ENTERO = new Tipo(Categoria.ENTERO, "entero", null);
    public static final Tipo DECIMAL = new Tipo(Categoria.DECIMAL, "decimal", null);
    public static final Tipo CADENA = new Tipo(Categoria.CADENA, "cadena", null);
    public static final Tipo BOOLEANO = new Tipo(Categoria.BOOLEANO, "booleano", null);
    public static final Tipo CARACTER = new Tipo(Categoria.CARACTER, "caracter", null);
    public static final Tipo VACIO = new Tipo(Categoria.VACIO, "vacio", null);
    public static final Tipo NULO = new Tipo(Categoria.NULO, "nulo", null);
    public static final Tipo DESCONOCIDO = new Tipo(Categoria.DESCONOCIDO, "desconocido", null);
    public static final Tipo ERROR = new Tipo(Categoria.ERROR, "error", null);

    public final Categoria categoria;
    public final String nombre;        // nombre que se muestra en los mensajes
    public final Class<?> claseJava;   // solo tipos externos hallados en el JDK; si no, null

    private Tipo(Categoria categoria, String nombre, Class<?> claseJava) {
        this.categoria = categoria;
        this.nombre = nombre;
        this.claseJava = claseJava;
    }

    /** Tipo de una clase declarada en el programa JavaES. */
    public static Tipo deClase(String nombre) {
        return new Tipo(Categoria.CLASE, nombre, null);
    }

    /** Tipo de una clase de Java (importada o de java.lang). Sus miembros no se verifican. */
    public static Tipo externo(String nombre, Class<?> claseJava) {
        return new Tipo(Categoria.DESCONOCIDO, nombre, claseJava);
    }

    public boolean es(Categoria c) { return categoria == c; }

    /** Tipos que participan en aritmetica. 'caracter' cuenta porque Java lo promueve a entero. */
    public boolean esNumerico() {
        return categoria == Categoria.ENTERO || categoria == Categoria.DECIMAL || categoria == Categoria.CARACTER;
    }

    public boolean esPrimitivo() {
        return esNumerico() || categoria == Categoria.BOOLEANO;
    }

    /** ERROR o DESCONOCIDO: no se puede opinar sobre este tipo, asi que no se reportan errores. */
    public boolean esIndeterminado() {
        return categoria == Categoria.ERROR || categoria == Categoria.DESCONOCIDO;
    }

    // ------------------------------------------------------------------
    // Compatibilidad de asignacion (mismas reglas que javac, para que la
    // traduccion a Java siempre compile):
    //   - identidad
    //   - ensanchamiento numerico: caracter -> entero -> decimal
    //   - nulo -> cadena o cualquier tipo-clase (nunca a primitivos)
    //   - clase A -> clase A (JavaES no tiene herencia)
    // Lo demas (decimal -> entero, booleano <-> numero, cadena <-> numero)
    // esta prohibido. La unica excepcion de javac (constante entera que
    // cabe en 'caracter') se trata aparte en AnalizadorSemantico porque
    // depende del VALOR de la expresion, no solo de su tipo.
    // ------------------------------------------------------------------
    public boolean esAsignableA(Tipo destino) {
        if (this.esIndeterminado() || destino.esIndeterminado()) {
            return true;
        }
        if (this.categoria == Categoria.VACIO || destino.categoria == Categoria.VACIO) {
            return false;
        }
        if (this.equals(destino)) {
            return true;
        }
        switch (this.categoria) {
            case CARACTER:
                return destino.categoria == Categoria.ENTERO || destino.categoria == Categoria.DECIMAL;
            case ENTERO:
                return destino.categoria == Categoria.DECIMAL;
            case NULO:
                return destino.categoria == Categoria.CADENA || destino.categoria == Categoria.CLASE;
            default:
                return false;
        }
    }

    /** Promocion numerica binaria de Java: si alguno es decimal -> decimal; si no -> entero. */
    public static Tipo promover(Tipo a, Tipo b) {
        if (a.categoria == Categoria.DECIMAL || b.categoria == Categoria.DECIMAL) {
            return DECIMAL;
        }
        return ENTERO;
    }

    /** Nombre del tipo equivalente en Java (accion semantica de traduccion de tipos). */
    public String enJava() {
        switch (categoria) {
            case ENTERO: return "int";
            // 'decimal' se traduce a double y no a float: el literal JavaES "9.5"
            // es un literal double en Java; con float no compilaria (haria falta "9.5f").
            case DECIMAL: return "double";
            case CADENA: return "String";
            case BOOLEANO: return "boolean";
            case CARACTER: return "char";
            case VACIO: return "void";
            default: return nombre;
        }
    }

    /** Valor por defecto de Java para este tipo (lo usa el traductor en locales sin inicializar). */
    public String valorPorDefectoEnJava() {
        switch (categoria) {
            case ENTERO: return "0";
            case DECIMAL: return "0.0";
            case BOOLEANO: return "false";
            case CARACTER: return "'\\0'";
            default: return "null";
        }
    }

    @Override
    public boolean equals(Object otro) {
        if (!(otro instanceof Tipo)) {
            return false;
        }
        Tipo t = (Tipo) otro;
        return categoria == t.categoria && nombre.equals(t.nombre);
    }

    @Override
    public int hashCode() {
        return categoria.hashCode() * 31 + nombre.hashCode();
    }

    @Override
    public String toString() {
        return nombre;
    }
}
