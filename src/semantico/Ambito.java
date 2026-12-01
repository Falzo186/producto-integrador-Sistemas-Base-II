import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

// ----------------------------------------------------------------------
// Ambito: un nivel de la tabla de simbolos para VARIABLES.
//
// Los ambitos forman una cadena hacia el padre:
//     bloque -> ... -> metodo -> clase -> global
// Buscar un nombre es subir por la cadena hasta encontrarlo (ambito
// lexico): gana siempre la declaracion mas cercana.
// ----------------------------------------------------------------------
public class Ambito {

    public enum Clase { GLOBAL, CLASE, METODO, BLOQUE }

    public final Clase clase;
    public final Ambito padre;
    private final Map<String, SimboloVariable> variables = new LinkedHashMap<>();

    public Ambito(Clase clase, Ambito padre) {
        this.clase = clase;
        this.padre = padre;
    }

    public void declarar(SimboloVariable simbolo) {
        variables.put(simbolo.nombre, simbolo);
    }

    /** Busca solo en este ambito (para detectar redeclaraciones). */
    public SimboloVariable buscarAqui(String nombre) {
        return variables.get(nombre);
    }

    /** Busca en este ambito y en todos los que lo envuelven. */
    public SimboloVariable buscar(String nombre) {
        for (Ambito a = this; a != null; a = a.padre) {
            SimboloVariable s = a.variables.get(nombre);
            if (s != null) {
                return s;
            }
        }
        return null;
    }

    // Busca solo entre locales y parametros del metodo actual (sin llegar a
    // atributos ni globales). Java prohibe que una local oculte a otra local
    // o a un parametro, pero SI permite ocultar un atributo: por eso esta
    // busqueda se detiene al salir del metodo.
    public SimboloVariable buscarEnMetodo(String nombre) {
        for (Ambito a = this; a != null && (a.clase == Clase.BLOQUE || a.clase == Clase.METODO); a = a.padre) {
            SimboloVariable s = a.variables.get(nombre);
            if (s != null) {
                return s;
            }
        }
        return null;
    }

    public Collection<SimboloVariable> variables() {
        return variables.values();
    }
}
