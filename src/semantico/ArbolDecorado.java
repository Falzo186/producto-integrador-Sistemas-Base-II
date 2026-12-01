import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.ParseTreeProperty;

// ----------------------------------------------------------------------
// ArbolDecorado: las ANOTACIONES que el analisis semantico cuelga de los
// nodos del arbol sintactico (el arbol en si no se modifica).
//
// Por que existe: el analisis de tipos, el analisis de flujo y la
// traduccion son recorridos separados. Para no recalcular lo mismo en
// cada uno, el primero deja anotado en cada nodo lo que descubrio y los
// siguientes solo lo consultan:
//
//   constantes -> valor constante de una expresion (para decidir flujo:
//                 mientras(verdadero), mientras(falso)...).
//   simbolos   -> a que declaracion se refiere un nombre, o que simbolo
//                 crea una declaracion.
//   usaLeer    -> si el programa llama a leer(): el traductor solo genera
//                 la clase de apoyo de lectura cuando hace falta.
// ----------------------------------------------------------------------
public class ArbolDecorado {
    private final ParseTreeProperty<Object> constantes = new ParseTreeProperty<>();
    private final ParseTreeProperty<Simbolo> simbolos = new ParseTreeProperty<>();
    public boolean usaLeer = false;

    public void anotarConstante(ParseTree nodo, Object valor) {
        if (valor != null) {
            constantes.put(nodo, valor);
        }
    }

    public Object constanteDe(ParseTree nodo) {
        return constantes.get(nodo);
    }

    public void anotarSimbolo(ParseTree nodo, Simbolo simbolo) {
        if (simbolo != null) {
            simbolos.put(nodo, simbolo);
        }
    }

    public Simbolo simboloDe(ParseTree nodo) {
        return simbolos.get(nodo);
    }

    /** Atajo: el simbolo del nodo si es una variable; si no, null. */
    public SimboloVariable variableDe(ParseTree nodo) {
        Simbolo s = simbolos.get(nodo);
        return s instanceof SimboloVariable ? (SimboloVariable) s : null;
    }
}
